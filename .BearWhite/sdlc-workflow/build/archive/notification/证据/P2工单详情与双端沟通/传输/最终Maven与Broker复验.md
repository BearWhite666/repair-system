# P2 通知传输最终复核

2026-12-27 21:25:00+08，当前完整项目 Maven 同步核心最终源码后执行 `mvn -o -B -ntp -Dtest=NoticeSocketGatewayTest,NoticeRabbitIntegrationTest test checkstyle:check`，BUILD SUCCESS / exit 0。

| 测试 | 结果 |
| --- | --- |
| NoticeRabbitIntegrationTest，真实独立 RabbitMQ | 6/6 |
| NoticeSocketGatewayTest，个人 WebSocket 及异常 relay 载荷 | 5/5 |
| Checkstyle | 0 违规 |

相对 P1 新增 3 个回归：实际两独立 Rabbit 连接 fanout 同时收到标准 chat hint、保持旧 FeedChanged；同账号多端能收到仅 `{"type":"chat.changed"}` 且异账号、未认证及撤权无法获提示；带额外工单 ID、未知类型、非法 ID 的载荷不转发。现有 5 个持久发布、TTL、DLX、终态落库故障恢复场景全部继续通过，P1 十进制字符串 revision 保持。

实际 CLI 结束时专用 transport vhost 五持久 quorum 队列 ready/unack/消费者均0，临时 fanout 队列已自动关闭，broker ping成功。测试只针对专有隔离 vhost，未触生产 repair-system vhost、数据库、服务、JAR 或 Git，不发送真实业务消息。源SHA和真实测试逐项见同目录JSON。先行验证不重复累计；业务端到端及页面验收另列。
