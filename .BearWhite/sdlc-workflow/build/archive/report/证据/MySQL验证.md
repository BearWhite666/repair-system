# MySQL 8.0.40 隔离验证

2026-12-19，使用新建数据目录、随机回环端口、空库 report_sdlc_test。未使用业务数据。首次 Flyway 发现 V4 已存在 category_icon，编号调整为 V5 后重新演练。补齐初态字段后再次从空库迁移 V1–V5。一次性实例均已正常停止并清理。

设置 REPORT_MYSQL_TEST_URL、REPORT_MYSQL_TEST_USER、REPORT_MYSQL_TEST_PASSWORD 后在 repair-server 执行 mvn -o -B test '-Dtest=Report*Test,ArchitectureTest' checkstyle:check。仅限空白一次性测试库，测试会清空夹具表。

- ArchitectureTest 8/8 通过。
- ReportControllerTest 和 ReportMySqlIntegrationTest 各 5 项，分别通过 4 项，分别跳过性能专项 1 项。ReportServiceTest 2/2 通过。
- 最终输出 Tests run: 20, Failures: 0, Errors: 0, Skipped: 2。BUILD SUCCESS。

两种数据库均执行 options（权限、目录、无密钥规则预填）、create（上传、第二个附件失败全事务回滚、重放、换参冲突、日志与审计、HIGH 截止时间、附件读取）、concurrentReplay（并发相同键，单工单号和单记录）、invalidInputs（描述空或 1001 字、4 个附件、6 MiB 文件均 40001 且不落库）。性能专项另在 H2 上启用。
