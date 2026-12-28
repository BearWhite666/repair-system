#!/usr/bin/env bash
# GitHub Actions 服务容器的本轮专用数据目录、账号和隔离标记。
set -euo pipefail
[[ "$GITHUB_ACTIONS" = true && "$MYSQL_ID" =~ ^[a-f0-9]{12,64}$ && "$REDIS_ID" =~ ^[a-f0-9]{12,64}$ && "$RABBIT_ID" =~ ^[a-f0-9]{12,64}$ ]]
case "$1" in
  integration) schemas=(tp_auth bootstrap_sdlc_test tp_category report_sdlc_test users_sdlc_test tp_task_contract tp_task_capacity tp_task_migration) ;;
  system|ui) schemas=(repair_e2e) ;;
  *) exit 2 ;;
esac
suffix=$(openssl rand -hex 6)
dir="$GITHUB_WORKSPACE/repair-server/target/test-pipeline-$suffix"
mkdir -p "$GITHUB_WORKSPACE/repair-server/target"
mkdir "$dir"
password=$(openssl rand -hex 20)
rabbit_pass=$(openssl rand -hex 20)
vhost="repair-notice-it-transport-$suffix"
echo "::add-mask::$password"
echo "::add-mask::$rabbit_pass"
sql() { docker exec -i "$MYSQL_ID" mysql -uroot -proot --batch -N; }
uuid=$(sql <<< 'select @@server_uuid')
redis=$(docker exec "$REDIS_ID" redis-cli info server | tr -d '\r' | sed -n 's/^run_id://p')
[[ "$uuid" =~ ^[0-9a-f-]{36}$ && "$redis" =~ ^[0-9a-f]{40}$ ]]
for schema in "${schemas[@]}"; do
  grant=$(sed 's/_/\\_/g' <<< "$schema")
  sql <<SQL
CREATE DATABASE $schema CHARACTER SET utf8mb4;
CREATE USER '$schema'@'%' IDENTIFIED BY '$password';
GRANT ALL ON \`$grant\`.* TO '$schema'@'%';
SQL
done
docker exec "$RABBIT_ID" rabbitmqctl add_vhost "$vhost"
docker exec "$RABBIT_ID" rabbitmqctl add_user "$vhost" "$rabbit_pass"
docker exec "$RABBIT_ID" rabbitmqctl set_permissions -p "$vhost" "$vhost" '.*' '.*' '.*'
{
  echo "TEST_PIPELINE_STORAGE=$dir"
  echo "TEST_PIPELINE_ID=$(openssl rand -hex 16)"
  echo "TEST_PIPELINE_MYSQL_PORT=13328"
  echo "TEST_PIPELINE_MYSQL_UUID=$uuid"
  echo "TEST_PIPELINE_MYSQL_PASSWORD=$password"
  echo "TEST_PIPELINE_REDIS_PORT=16407"
  echo "TEST_PIPELINE_REDIS_RUN_ID=$redis"
  echo "SPRING_DATA_REDIS_PORT=16407"
  echo "REDIS_PORT=16407"
  echo "NOTICE_TRANSPORT_IT_ENABLED=true"
  echo "NOTICE_TRANSPORT_IT_PORT=15682"
  echo "NOTICE_TRANSPORT_IT_VHOST=$vhost"
  echo "NOTICE_TRANSPORT_IT_USERNAME=$vhost"
  echo "NOTICE_TRANSPORT_IT_PASSWORD=$rabbit_pass"
} >> "$GITHUB_ENV"
