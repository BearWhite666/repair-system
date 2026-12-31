# CI 设计

- 项目：校内报修系统（repair-system）
- 上游：[工程规范](../standards/工程规范.md)、[测试计划](../tests/测试计划.md)
- 配置：仓库根的 `.github/workflows/ci.yml`（日常）和 `.github/workflows/test-special.yml`（手动专项）。以下命令以对应任务的工作目录为准。本次文档迁移依据配置和源码，不附新运行结果。

## 验证目标

阻断未同步目标分支的 PR、编译或静态规则失败、必需用例未执行、数据库或消息契约破坏、跨角色闭环退化。仓库门禁要求保持现有十个检查名称；远端保护规则的实际设置以对应仓库为准。技术通过、用户验收和发布授权分别核对。

## 静态检查

- `branch-up-to-date` 检出 PR head，检查目标分支最新提交是否是其祖先。
- `backend-static` 在 `repair-server` 运行 `mvn -B checkstyle:check` 和 `mvn -B test -Dtest=ArchitectureTest`；在根目录运行 `node scripts/check-test-results.mjs architecture`。
- `frontend-lint` 在 `repair-web` 运行 ESLint、Prettier 和 `npm run stylelint -- --ignore-disables`；根目录运行 Token 与组件复用脚本、测试清单和检查器回归测试、`node .agents/skills/sdlc-workflow/scripts/sdlc-check.mjs --root . --strict-ui`。历史 UI 证据门禁需取回指定提交并核对祖先关系。
- `python-static` 在 `repair-ai` 安装 Linux 锁定依赖并运行 `python -m pip check`、`python -B scripts/check.py static`，统一调用 Ruff、strict Mypy 和 Import Linter。

## 分层测试

| 远端 Job | 入口与边界 | 证据 |
|---|---|---|
| `backend-tests` | `repair-server` 执行 `mvn -B test`：Java 单元和常规 H2 接口测试，使用该 Job 的 Redis 7 服务。架构、外部服务集成及专项用例有独立入口。根目录执行 `node scripts/check-test-results.mjs backend` 核对实际结果。 | `surefire-reports`，来自 `repair-server/target/surefire-reports/` |
| `backend-integration` | 根目录执行 `bash scripts/ci-isolation.sh integration`；在 `repair-server` 按工作流的 `-Dtest=` 名单执行 Auth、AdminBootstrap、Category、Report、UserAdmin、Task 契约/容量/V17 迁移及 Notice RabbitMQ 测试。根目录执行 `node scripts/check-test-results.mjs integration`。 | `integration-surefire-reports` |
| `frontend-unit` | 在 `repair-web` 执行 `npm run test:unit`（Vitest），验证前端组件及逻辑。 | Job 日志 |
| `frontend-e2e` | 构建 Java 包，安装 Chromium；根目录依次执行 `bash scripts/ci-isolation.sh system`、`bash scripts/ci-browser.sh system`。在 `repair-web` 以 `E2E_BASE_URL=http://127.0.0.1:5174` 运行 `npm run test:system`；根目录执行 `node scripts/check-test-results.mjs system`。 | `system-evidence`，来自 `repair-web/test-results/` |
| `python-tests` | 在 `repair-ai` 执行 `python -B scripts/check.py tests`，运行离线单元、集成与契约测试；核心语句覆盖 ≥85%、分支 ≥75%。使用 fake/mock provider 和受限回环。 | `python-test-evidence` 中的 `.quality/junit.xml`、`coverage.json`、`summary.json` |

Java 核验依据 `scripts/java-test-contract.json` 的必需实例身份及报告，结合 `scripts/check-test-inventory.mjs` 追踪用例清单。系统证据核对真实浏览器旅程与运行身份。日志中确认是否出现零测试、关键用例跳过或缺少报告。

## 构建

- `frontend-build` 使用 Node.js 22，依赖由 `repair-web/package-lock.json` 锁定，运行 `npm ci --prefer-offline --no-audit`。根目录运行 `node scripts/check-ui-ci.mjs`，在 `repair-web` 运行 `npm run build`（Vue 类型检查、Vite 构建）和 `npm run typecheck:system`。`repair-web/dist/` 为当前构建产物，日常 Job 未配置上传发布包。
- `frontend-e2e` 使用 Temurin JDK 17，在 `repair-server` 运行 `mvn -B -DskipTests package`，由启动脚本消费 `target/repair-server-0.1.0-SNAPSHOT.jar`。跳过测试仅用于这一构建步骤，测试由对应 Job 独立执行。Python 使用 CPython 3.12 Linux 锁文件。

## 专项

`test-special.yml` 由人工触发，`offline-special` 限时 25 分钟。预备 JVM、Python、浏览器和独立 Redis，校验 Redis 容器和运行身份后从根目录执行 `bash scripts/ci-special.sh all`。结果在 `offline-special-evidence`，含后端专项日志、报告和浏览器证据。按任务风险选择性能、离线回放、Python 回环或专项浏览器；`repair-web` 的 `npm run test:ui:affected`、`npm run test:ui -- --feature <模块>` 和 `npm run test:ui:all` 用于定向检查及既有业务断言。实际用户验收和需真实 API 的评测另有授权和证据。数据库迁移先对副本演练，高风险触发条件见测试计划。

## 触发

- 日常 `CI` 由目标为 `main` 或 `master` 的 PR、这两个分支 push 和手动调用触发。PR 包含十个 Job，其他触发跳过 `branch-up-to-date`。功能分支 push 不单独跑一轮；同一 PR 新运行取消旧运行。没有改动路径过滤。
- 本地先按改动选定向入口。前端、Java 见上表，Python 使用 `python -B scripts/check.py all`。真实系统和集成仅在预检通过的独立环境运行。上传前引用条件一致的本地证据，补失效或缺失的必要项。
- 合并和发布核对目标提交或合并结果的真实远端运行链接、各必需 Job 日志和报告。仓库内上述工作流提供验证，发布操作有独立授权；未见单独的自动发布工作流。

## 依赖并行

日常 Job 无 `needs`，在各自 Ubuntu runner 并行；每个 Job 内按安装、预检、运行、核验顺序。集成与系统 Job 各自使用 MySQL 8.0、Redis 7、RabbitMQ 4.2 容器及专用映射端口。隔离脚本在一次性环境准备本轮数据库、凭据及识别条件；系统应用只绑定回环，启动前后核对应用身份、等待健康并造合成数据。依据 `scripts/ci-isolation.sh` 与 `scripts/ci-browser.sh` 的当前环境变量复现，禁止回退到开发或生产服务。

## 耗时治理

已使用 npm、Maven 和 pip 下载缓存，日常 CI 区分定向单元、真实集成、真实系统与手动专项。重复的 npm 安装、Java 构建和真实服务启动分布于隔离 Job，各 Job 验证的断言、环境和用途不同。当前配置未给日常 Job 设项目耗时预算；也未从远端提取本轮耗时或历史发现。治理时按实际运行记录每个 Job 的触发频率、排队与环境启动、关键路径、资源成本和历史独有失败；对比调整前后的反馈时延、诊断和漏检风险，完整保留必需验证。

## 失败处理

检查失败、缺失、取消或错误跳过时先查看该 Job 版本、测试身份、日志和报告。报告上传的 `warn/ignore` 仅控制取证步骤，不能抵销前序失败或必需用例缺失。环境失败先确认隔离与服务身份、修复后在同一目标版本重跑，记录重试前后的证据。分支落后时同步目标分支后以新提交验证。远端必需项缺乏事实证据时保持待验证；变更 required checks 需先观察相应 Job 真实运行，再按授权调整。
