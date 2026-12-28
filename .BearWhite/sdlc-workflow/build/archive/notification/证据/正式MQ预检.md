# 正式 RabbitMQ 接入预检

用户已授权正式接入独立 RabbitMQ vhost、可靠通知投递及 WebSocket。本预检不启动业务应用、不操作运行数据库、不发布真实或合成业务消息。

- 本机 RabbitMQ 原生 diagnostics ping 在操作前后均成功。
- 新建独立 vhost `repair-system` 及非管理员服务账号 `repair-system-notifier`。CLI 核对该账号仅在此 vhost 拥有 `^repair\.notice\..+$` configure、write、read 权限，用户管理标签为空。原有共享 vhost 和用户未改动。
- 使用该账号实际 AMQP 鉴权并声明与已验收配置一致的四交换机、五持久队列及对应绑定；另验证单节点临时信号队列可声明、绑定，随连接关闭自动销毁。未发送载荷。
- CLI 实查五持久队列皆 quorum、durable，ready/unacked/consumers 均 0。主队列保留 `at-least-once` DLX、`reject-publish`、`x-delivery-limit=-1`；三重试队列 TTL 为 5000/30000/120000 毫秒，可靠 DLX 回原业务交换机。死信队列持久化。
- 服务凭据以 Windows 当前用户 DPAPI 加密保存于本机用户目录（不入 Git、不上传），目录 ACL 仅当前用户及 SYSTEM。启动助手只在当前进程恢复环境，配置 AMQP 模式、Rabbit 健康检查和两个允许 Origin：`http://localhost:12636`、`http://127.0.0.1:12636`。
- 到此仅 MQ 准备就绪。Java/Vue 启停、V11 正式迁移和完整端到端验证由部署步骤另行执行。

## 安全退出 AMQP 模式

若需回退，先停止接纳新业务、停止 AMQP 应用及其定时发布；保留数据库、所有持久队列和死信，不清空、不删除正式 vhost。复核消息计数与出箱行，尤其 CLAIMED/PUBLISHED/FAILED 未最终确认时不得直接切模式。先按原始业务键、收件人和处理状态进行受控核对；不能安全确认的事件保留待修，不做批量重放。待投递状态对账完成后，使用同一 V11 代码及现有数据库，以 DIRECT 模式接续待投递记录，实际重启及权限健康验证需另行按授权执行。不得直接降级数据库或破坏原有 V10 数据。

本文件不含凭据、账户资料或用户业务数据。
