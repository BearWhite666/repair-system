#!/usr/bin/env bash
# 后端和前端均使用本轮服务，禁止连接常驻应用。
set -euo pipefail
[[ "$GITHUB_ACTIONS" = true && "$TEST_PIPELINE_ID" =~ ^[a-f0-9]{32}$ ]]
case "$1" in
  system) seed=system-seed.sql ;;
  ui) seed=e2e-seed.sql ;;
  *) exit 2 ;;
esac
[[ "$(docker exec "$MYSQL_ID" mysql -uroot -proot -Nse 'SELECT @@server_uuid')" = "$TEST_PIPELINE_MYSQL_UUID" ]]
export SPRING_PROFILES_ACTIVE=test SPRING_FLYWAY_ENABLED=true SPRING_SQL_INIT_MODE=never APP_DEV_SEED_ENABLED=false
export DB_URL='jdbc:mysql://127.0.0.1:13328/repair_e2e?serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false'
export DB_USERNAME=repair_e2e DB_PASSWORD="$TEST_PIPELINE_MYSQL_PASSWORD"
export REDIS_HOST=127.0.0.1 RABBITMQ_HOST=127.0.0.1 RABBITMQ_PORT=15682
export RABBITMQ_USERNAME="$NOTICE_TRANSPORT_IT_USERNAME" RABBITMQ_PASSWORD="$NOTICE_TRANSPORT_IT_PASSWORD" RABBITMQ_VIRTUAL_HOST="$NOTICE_TRANSPORT_IT_VHOST"
export NOTIFICATION_DELIVERY_MODE=AMQP NOTIFICATION_WS_ORIGINS=http://127.0.0.1:5174 NOTIFICATION_RABBIT_HEALTH_ENABLED=true
export EMERGENCY_PRODUCTION_PRIMARY_SECONDS=8 EMERGENCY_PRODUCTION_BACKUP_SECONDS=12 EMERGENCY_PRODUCTION_POLL_MS=250
export EMERGENCY_PRODUCTION_REMINDER_SECONDS=2 EMERGENCY_PRODUCTION_QUOTA=20 EMERGENCY_PRODUCTION_MODEL_ENABLED=false EMERGENCY_PRODUCTION_EXTERNAL_DATA_AUTHORIZED=false
export REPORT_STORAGE="$TEST_PIPELINE_STORAGE/attachments" REPORT_AI_URL='' APP_USERS_IMPORT_SECRET="$(openssl rand -hex 32)"
export VITE_NOTIFICATION_API_TARGET=http://127.0.0.1:18180
wait_for() {
  for attempt in {1..90}; do
    kill -0 "$1" || { tail -80 "$3"; exit 1; }
    if curl -fsS "$2" 2>/dev/null | grep -Fq "$4"; then return; fi
    sleep 1
  done
  tail -80 "$3"; exit 1
}
# 系统旅程使用真实隔离离线 Agent 验证模型降级与 Python 负责的险情判断，绝不调用外部模型。
if [[ "$1" = system ]]; then
  export REPAIR_AGENT_TOKEN="$(openssl rand -hex 32)" REPAIR_AI_MODE=offline REPAIR_ASSISTANT_MODE=offline
  export ASSISTANT_AGENT_ENABLED=true ASSISTANT_AGENT_PORT=18766
  (cd repair-ai && exec nohup python -m repair_ai --port 18766) >assistant.log 2>&1 &
  wait_for "$!" http://127.0.0.1:18766/health/ready assistant.log '"status":"ok"'
fi
nohup java -jar repair-server/target/repair-server-0.1.0-SNAPSHOT.jar --server.address=127.0.0.1 --server.port=18180 >backend.log 2>&1 &
wait_for "$!" "$VITE_NOTIFICATION_API_TARGET/actuator/health" backend.log '"UP"'
docker exec -i -e MYSQL_PWD="$DB_PASSWORD" "$MYSQL_ID" mysql --default-character-set=utf8mb4 -urepair_e2e repair_e2e < "repair-server/src/test/resources/db/seed/$seed"
cd repair-web
mkdir -p node_modules/.cache
echo "$TEST_PIPELINE_ID" >node_modules/.cache/.pipeline-id
nohup node node_modules/vite/bin/vite.js --config vite.pipeline.config.ts --host 127.0.0.1 --port 5174 --strictPort >frontend.log 2>&1 &
wait_for "$!" http://127.0.0.1:5174/__test_pipeline frontend.log "$TEST_PIPELINE_ID"
