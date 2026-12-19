# SQL 测试种子

- `e2e-seed.sql` 仅为 GitHub Actions 的独立 `repair_e2e` 数据库准备测试账号与档案。不要对业务 `repair` 库执行。
- 数据库结构变更只进 `repair-server/src/main/resources/db/migration/`，由 Flyway 按顺序执行；测试种子不会被 Flyway 自动运行。
- 学校正式院系、部门和楼栋目录按 `docs/users-profile-catalogs.md` 单独配置，不在此目录伪造，也不作为产品迁移种子。
