## 全局架构

- 当前项目使用的前端框架为：Vue 3 SPA
- 当前项目使用的 UI 组件库为：Element Plus
- 当前项目的图标方案为：外部组件库
- 图标方案明细为：`@iconify/vue`
- 当前项目使用的 CSS 方案为：Tailwind CSS
- 本项目的设计规范资产位于：`.BearWhite/sdlc-workflow/ui/design.md`
- 本项目的 CSS 配置文件位于：`repair-web/tailwind.config.ts`（与 `repair-web/src/styles/tokens.css`）
- 页面布局、操作路径与交互写在 `feature-index.json` 的 `uiDesignPath` 指向的功能 UI 设计文档；旧资料中有关功能设计 §3.1 的布局指引以现行 `uiDesignPath` 为准。`ui/design.md` 维护项目级 Token、组件规范与全局布局规则。
- 图标只能来自上述图标方案；严禁使用 Emoji 作为图标，严禁自行切换图标方案
- UI 代码必须同时遵守 UI 底线规范与本项目 `design.md` 的 Token 体系

## 后端架构

- 当前项目使用的后端框架为：Spring Boot 3（Java 17 target）
- 当前项目使用的持久层为：MyBatis Plus
- Java 后端物理包统一按 `controller → service → mapper → entity` 分层；`util`、`filter`、`config` 为横切包
- `common` 再按 `response`（统一响应/分页）、`error`（错误码/异常/处理器）、`dto`（跨层请求响应）、`security`（JWT/权限上下文）分包
- Mapper 负责数据库访问，不把 SQL 写进 Controller 或 Service
- 每个 Java 类与每个函数必须有中文 JavaDoc

## 项目工作流与文档

- 唯一流程入口：[软件工程工作流](.agents/skills/sdlc-workflow/SKILL.md)。当前进度先读 `.BearWhite/sdlc-workflow/state.md` 顶部短卡，按功能索引精准读取。用自然中文报告正在修改哪个功能、已完成什么、下一步是什么，不对用户暴露内部阶段编号。
- 项目工作流根为 `.BearWhite/sdlc-workflow/`。以 `feature-index.json` 定位既有功能、全局业务文档、UI 资源入口和历史依据；新功能每个独立维护 `design/<feature>/详细设计.md`，并将测试报告、适用的用户验收记录留在本功能目录。不新增实施或归档副本，不改动旧 `build/archive/`；已有功能在下次实际维护时渐进迁移，未触及的不重写。
- 系统架构是当前快照，仅在跨模块职责、边界、部署、共享接口/数据契约变化时更新相应章节；公开接口、表和测试计划维持现有入口。功能设计引用公共契约，不同步手抄多份正文。
- **界面开发前置门禁：** 新页面、整页/弹窗/抽屉整体布局重构或重大交互变化必须按 [UI 设计门禁](.agents/skills/sdlc-workflow/commands/sdlc-ui.md) 先检索同类页面、生成并展示本轮新效果图、获得本人明确确认，并执行 `ui-design-gate.mjs check` 通过后才可编码或分派编码；不允许直接实现再补图。只有不改整体布局和交互的明确单点小修可直接实施。
- 用户真实体验决定界面是否通过；静态复用与 Token 约束继续执行。正式组件、候选组件及正式/候选 Token 表由索引 ui 路径唯一定位；`docs/pending-specs/` 仍只保留已有候选规范资料，不代替资源生命周期登记。用户同意设计不等于已验收。
- 在仓库根执行 `node .agents/skills/sdlc-workflow/scripts/sdlc-check.mjs --root . --summary`，查看完整缺口和警告。该现有 CI 门禁已调用 `resource-consistency-check.mjs`，校验 UI 文档索引登记、无 UI 声明与页面静态路由源码一致性；不另跑重复检查。CI/诊断需要机器结果时改用 `--json`。需要测试条目时用 `node .agents/skills/sdlc-workflow/scripts/business-resource-search.mjs --feature <id> --resource tests --id <TC-ID>`。
- 业务上下文不足且功能 ID 未知时，用 `node .agents/skills/sdlc-workflow/scripts/resource-catalog.mjs --domain business --list` 选功能。已知 ID 时可用 `node .agents/skills/sdlc-workflow/scripts/business-resource-search.mjs --feature <ID> --resource <类型>` 直接查所需资源，仅需文件入口时用目录的 `--domain business --feature <ID>`。需要挑选参考页面时，用 `node .agents/skills/sdlc-workflow/scripts/resource-catalog.mjs --domain ui --kind page` 看简介，可加 `--group <类别>` 筛选或用 `--groups` 看分类统计。已知页面 ID 时可直接查详情，例如 `node .agents/skills/sdlc-workflow/scripts/ui-resource-search.mjs --kind page --id admin-users`，读取该页设计小节及源码中的路由、组件关系。组件和 Token 按实际需要直接查正式类别（`--status formal`），无适用项才查同类别候选（`--status candidate`）；两表不匹配时才首次真实实现并登记候选。确认另一个实际使用场景同职责／同语义后，复用或抽离并在同一变更迁入正式表，移出候选；不按查询次数晋升、不复制 Token 值。正式 Token 索引在全局 `.BearWhite/sdlc-workflow/ui/design.md` 内；晋升时同步增量维护该文档中对应的组件职责或 Token 语义规范，首次候选不修改正式规范，登记表只提供检索元数据。明确的小修直接定位源码，不固定全量检索，详见[资源检索设计](.BearWhite/sdlc-workflow/design/sdlc-workflow/详细设计.md)。
- 任务收尾只清理本轮无后续用途、无人引用的临时输出。不要删除正式证据、待验收记录、已登记组件、历史归档、数据库备份或他人文件。

## CI 与静态检查

- 日常业务 CI 由主干 push、PR 与手动触发。保留 `branch-up-to-date`、`backend-tests`、`backend-static`、`backend-integration`、`frontend-build`、`frontend-lint`、`frontend-unit`、`frontend-e2e`、`python-static`、`python-tests` 检查名；不由功能分支 push 重复触发整轮。
- 前端日常门禁：ESLint、Prettier、Stylelint、组件复用和设计 Token 脚本、Vitest、类型及构建。系统入口 `npm run test:system` 仅执行真实合成闭环，必须使用预检的独立环境。既有浏览器测试入口 `npm run test:ui:affected`、`npm run test:ui -- --feature <模块>`、`npm run test:ui:all` 保留用于专项排查或验证已有业务断言，不是用户体验的前置门禁，不进入日常 CI。组件复用：`node scripts/check-ui-reuse.mjs`；Token：`node scripts/check-ui-token-styles.mjs`（仓库根）。
- 后端日常门禁：`mvn -B test`（Java 单元/H2 常规接口）、`mvn -B checkstyle:check`、`mvn -B test -Dtest=ArchitectureTest`（架构规则不重复执行）、独立真实 MySQL/Redis/RabbitMQ 组。后端预期结果及安全前置以 `.github/workflows/ci.yml`、`scripts/ci-isolation.sh`、`scripts/check-test-results.mjs` 为准。性能、离线回放、Python 回环与专项浏览器走独立入口。
- 小修开发时默认不跑套件；排障或高风险变更做相应定向验证。上传前核对代码、测试、依赖、环境、数据与范围，仅补缺失或失效的必要项；PR 仍在干净环境实跑规定的十个任务，本地通过不等于远端通过。测试、迁移和清理限于本轮一次性资源，未验证隔离不得退回开发或生产环境。新增 GitHub Job 先跑绿并观察，再经授权调整 required checks。
- ArchUnit 校验实际包依赖，不使用冻结文件；新增违规直接失败。

## 用户管理部署检查

- 已有数据库先备份并用副本演练 Flyway V2，确认现有管理员可用原学号或工号登录；发布匹配的前后端，不回改 V1。登录接口使用 `employeeNo`。
- 空库先迁移并导入正式组织字典（四位组织码保留前导零、稳定学院 ID），再设置 `ADMIN_ORG_CODE`、`ADMIN_START_YEAR` 和受控的 `ADMIN_INITIAL_PASSWORD`。首位管理员按学院流水发新版工号，重启不重发，也不自动改已有账号。
- `/admin/users` 提供用户管理和 CSV 导入，文件上限 2 MiB；修正后只重传失败行。正式环境使用专用 `APP_USERS_IMPORT_SECRET`，不提交真实密码或密钥；可预测的演示临时密码不得直接用于正式部署。

## Python 工程质量
- `repair-ai` 使用 CPython 3.12、FastAPI、LangChain、LangGraph；运行和 test/dev 依赖均由 `pyproject.toml` 声明，分别锁定 Windows/Linux CPython 3.12 完整依赖闭包，变更后执行 pip check。
- Python 上传验证与 CI 使用 `python -B scripts/check.py all`（repair-ai 目录），含 Ruff 格式/导入排序/命名 N/现代语法 UP、strict Mypy（全部 repair_ai 源码）、Import Linter（services 不反向依赖 controller；config/filter/util 不依赖 controller/service/app；controller 不直接调用 llm provider）、pytest 单元/集成/契约和覆盖率门禁（核心语句 ≥85%、分支 ≥75%）。
- Python 公开类、方法（含显式构造方法）、函数和嵌套公开类必须使用中文编写描述职责的非空 docstring（Ruff D101/D102/D103/D106/D107/D419），必要时说明输入、结果、异常或副作用。说明性代码注释也使用中文，技术名称及工具指令保留原样。适用于生产模块及公开维护脚本；仅 tests 目录可豁免缺失文档的五项规则，D419 不豁免。中文规范由代码审查落实；既有 python-static CI 的 Ruff 强制检查缺失或空 docstring，不判断注释语言。
- 默认测试禁止真实 API、真实业务库与真实通知：使用临时配置、合成凭证、fake/mock provider 和最小 loopback 许可；H2 单独隔离联调。CI 增量 `python-static`、`python-tests` 使用同一入口并保存测试/覆盖率证据。真实 API 评测须独立授权，不属于此门禁。

- 测试清单迁移和增量登记按实际断言与参数逐例追踪；保留既有浏览器实例的去向。Java 必需实例用完整身份契约核验，不能只对数量。
