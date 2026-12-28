## 全局架构

- 当前项目使用的前端框架为：Vue 3 SPA
- 当前项目使用的 UI 组件库为：Element Plus
- 当前项目的图标方案为：外部组件库
- 图标方案明细为：`@iconify/vue`
- 当前项目使用的 CSS 方案为：Tailwind CSS
- 本项目的设计规范资产位于：`.BearWhite/sdlc-workflow/ui/design.md`
- 本项目的 UI 决策记录位于：`.BearWhite/sdlc-workflow/ui/UI-UX-Pro-Max决策记录.md`
- 本项目的 CSS 配置文件位于：`repair-web/tailwind.config.ts`（与 `repair-web/src/styles/tokens.css`）
- 页面级布局决策写在功能设计 §3.1，`design.md` 只写项目级 Token、组件规范与全局布局规则
- 图标只能来自上述图标方案；严禁使用 Emoji 作为图标，严禁自行切换图标方案
- UI 代码必须同时遵守 UI 底线规范与本项目 `design.md` 的 Token 体系

## 后端架构

- 当前项目使用的后端框架为：Spring Boot 3（Java 17 target）
- 当前项目使用的持久层为：MyBatis Plus
- Java 后端物理包统一按 `controller → service → mapper → entity` 分层；`util`、`filter`、`config` 为横切包
- `common` 再按 `response`（统一响应/分页）、`error`（错误码/异常/处理器）、`dto`（跨层请求响应）、`security`（JWT/权限上下文）分包
- Mapper 负责数据库访问，不把 SQL 写进 Controller 或 Service
- 每个 Java 类与每个函数必须有 JavaDoc

## 文档模型

- 架构工作文档：`architecture/架构设计.md`（系统上下文、包图、部署）、`architecture/接口文档.md`（API 维护视图）、`architecture/数据库表.md`（表维护视图）与 `architecture/功能实现索引.md`（功能增量定位）。
- 功能设计：`build/<feature>/功能设计.md`，保留流程、文件、类/算法增量、§3.1 前端 UI 增量（页面合同、布局决策、组件复用表、参考页面、Pro Max 引用、视觉验证计划），以及接口/数据库/测试的设计视图（§5/§6/§7）；设计评审只看功能设计。
- UI 记录分工：`ui/design.md` 只写项目级 Token、组件规范（含已批准新增组件）与 §9.1 全局布局规则；页面级布局写在功能设计 §3.1；`ui/UI-UX-Pro-Max决策记录.md` 追加记录所有 Pro Max 查询与采纳决策；视觉门证据写 `build/<feature>/证据/UI验收.md` 、`证据/UI验收.json` 与 `证据/视觉截图/`。
- 接口、表与测试各有两份同源视图：设计视图在功能设计 §5/§6/§7，维护视图在 `architecture/接口文档.md`、`architecture/数据库表.md`、`tests/测试计划.md`；两处内容一致，改动必须同次同步。后续维护代码/测试看维护视图。
- 测试计划：`tests/测试计划.md` 按模块/功能往下写，慢慢补全，包含覆盖准则、用例挑选方法与 TC；每个功能的测试报告放 `build/<feature>/测试报告.md`，不写全局测试报告，不建缺陷台账。
- `build/` 只放当前功能与归档：完成的功能放 `build/archive/<feature>/`（功能设计、测试报告、功能归档），不与当前功能混放。
- 不保留概要设计、详细设计、legacy 目录；所有当前事实在架构设计、接口文档、数据库表、功能设计、测试计划与索引中。
- 架构图源与矢量放 `architecture/diagrams/`；功能专属图放 `build/<feature>/diagrams/`，`.png` 预览与对应 `.md` 同级，随功能归档。架构目录只放跨功能图（上下文、包图、部署）。
- 图表源文件格式为 `.puml`/`.svg`/`.mmd`；改图先改源文件，不手改 SVG/PNG。
- 同一事实只写一处：接口进 `architecture/接口文档.md`，表结构进 `architecture/数据库表.md`，类/算法进功能设计，架构设计只写跨功能结构。
- 需求文档已有业务/边界/异常流程图；功能设计只写实现流程，不重画需求流程图。
- `state.md` 由 Agent 维护和使用，用户主要看顶部状态；`traceability.md` 由 Agent 维护，用户在大项目中用它定位关系。
- 每个功能完成后归档到 `build/archive/<feature>/`，并在 `architecture/功能实现索引.md` 更新状态；每 3–5 个功能刷新一次架构设计快照。

## CI 与静态检查

- 日常业务 CI 由主干 push、PR 与手动触发。保留 `branch-up-to-date`、`backend-tests`、`backend-static`、`backend-integration`、`frontend-build`、`frontend-lint`、`frontend-unit`、`frontend-e2e`、`python-static`、`python-tests` 检查名；不由功能分支 push 重复触发整轮。
- 前端日常门禁：ESLint、Prettier、Stylelint、组件复用和设计 Token 脚本、Vitest、类型及构建。系统入口 `npm run test:system` 仅执行真实合成闭环，必须使用预检的独立环境。既有浏览器验收入口 `npm run test:ui:affected`、`npm run test:ui -- --feature <模块>`、`npm run test:ui:all`，不进入日常 CI；手动验收单独执行。
- 后端日常门禁：`mvn -B test`（Java 单元/H2 常规接口）、`mvn -B checkstyle:check`、`mvn -B test -Dtest=ArchitectureTest`（架构规则不重复执行）、独立真实 MySQL/Redis/RabbitMQ 组。后端预期结果及安全前置以 `.github/workflows/ci.yml`、`scripts/ci-isolation.sh`、`scripts/check-test-results.mjs` 为准。性能、离线回放、Python 回环与专项浏览器走独立入口。
- 小改动默认不强制本地全量自动测试，上传前按范围执行必要验证。测试、迁移和清理限于本轮一次性资源，未验证隔离不得退回开发或生产环境。新增 GitHub Job 先跑绿并观察，再经授权调整 required checks。
- ArchUnit 校验实际包依赖，不使用冻结文件；新增违规直接失败。

## 工作流执行入口

- 项目唯一流程使用 .agents/skills/sdlc-workflow/SKILL.md，运行状态只读 .BearWhite/sdlc-workflow/state.md。
- sdlc:ui 维护全局规范，sdlc:build 按 B1–B6 推进。当前子阶段记录在 state.md，不把实施基线当完成归档。
- 单独修组件、后端文件或维护已归档功能，也按 SDLC Skill 的「独立改动的文档核对」收尾；仅同步实际受影响的文档，未改须说明原因。
- 复用检查运行 node scripts/check-ui-reuse.mjs；完整检查运行 node .agents/skills/sdlc-workflow/scripts/sdlc-check.mjs --root . --strict-ui。
- 所有已实施 UI 功能严格要求结构化证据。FAIL 始终阻断 B4/B6，原验收记录保持原范围。
- 每份前端 `UI验收.md` 必须含「组件验收」，逐项列出使用位置、直接或嵌套复用、处理方式及原因、组件库控件、候选规范和受影响页面回归结果。`UI验收.json` 的 `reuse` 同步记录，失败时也不能省略。未收录的可复用组件须在 `docs/pending-specs/<组件名>.md` 补齐尺寸规格、状态颜色、交互反馈，并登记至 `docs/ui-assets.md`。已有规范引用 `design.md` §8 具体小节。没有新增候选也要明示，收录前保留候选文件。
- 历史版本由 Git 保存，不保留旧流程目录、兼容入口或旧文件副本。必要的 B1 实施基线按新协议保存。
- 任务收尾时，确认必要证据已保存后，清理本轮生成且无后续用途或引用的临时日志、截图、草稿和中间报告。临时输出优先写到 Git 忽略目录；不清理正式证据、用户验收记录、组件登记、数据库备份或他人的文件。

## 用户管理部署检查

- 已有数据库先备份并用副本演练 Flyway V2，确认现有管理员可用原学号或工号登录；发布匹配的前后端，不回改 V1。登录接口使用 `employeeNo`。
- 空库先迁移并导入正式组织字典（四位组织码保留前导零、稳定学院 ID），再设置 `ADMIN_ORG_CODE`、`ADMIN_START_YEAR` 和受控的 `ADMIN_INITIAL_PASSWORD`。首位管理员按学院流水发新版工号，重启不重发，也不自动改已有账号。
- `/admin/users` 提供用户管理和 CSV 导入，文件上限 2 MiB；修正后只重传失败行。正式环境使用专用 `APP_USERS_IMPORT_SECRET`，不提交真实密码或密钥；可预测的演示临时密码不得直接用于正式部署。

## Python 工程质量
- `repair-ai` 使用 CPython 3.12、FastAPI、LangChain、LangGraph；运行和 test/dev 依赖均由 `pyproject.toml` 声明，分别锁定 Windows/Linux CPython 3.12 完整依赖闭包，变更后执行 pip check。
- Python 修改默认运行 `python -B scripts/check.py all`（repair-ai 目录），含 Ruff 格式/导入排序/命名 N/现代语法 UP、strict Mypy（全部 repair_ai 源码）、Import Linter（services 不反向依赖 controller；config/filter/util 不依赖 controller/service/app；controller 不直接调用 llm provider）、pytest 单元/集成/契约和覆盖率门禁（核心语句 ≥85%、分支 ≥75%）。
- Python 公开类、方法（含显式构造方法）、函数和嵌套公开类必须使用中文编写描述职责的非空 docstring（Ruff D101/D102/D103/D106/D107/D419），必要时说明输入、结果、异常或副作用。说明性代码注释也使用中文，技术名称及工具指令保留原样。适用于生产模块及公开维护脚本；仅 tests 目录可豁免缺失文档的五项规则，D419 不豁免。中文规范由代码审查落实；既有 python-static CI 的 Ruff 强制检查缺失或空 docstring，不判断注释语言。
- 默认测试禁止真实 API、真实业务库与真实通知：使用临时配置、合成凭证、fake/mock provider 和最小 loopback 许可；H2 单独隔离联调。CI 增量 `python-static`、`python-tests` 使用同一入口并保存测试/覆盖率证据。真实 API 评测须独立授权，不属于此门禁。


- UI 按影响范围验收：功能分支默认与目标主分支的 merge-base 比较；主分支使用上次有效验收的祖先提交（`UI_BASE_REF` / 手动 Workflow 的 base），缺失或不可靠时全量。全局初始化及路由壳传递依赖（含 theme、icons）覆盖全部功能和主题。293 条旧实例为迁移子集，新增 UI 实例先增量登记再运行，禁止未登记/静默漏项；Java 强制实例用完整身份契约校验，不能只对数量。

- **面向用户的表达规范**：项目内部编号（例如 B1–B6、U/P/I/S、TC 等）是状态机、诊断、追踪及内部证据的键，必须保留，不能用作用户可见的阶段名称、标题、选项、进度提问、确认问句或交付汇报。除非用户明确要求查看内部编号，始终把它们转换成实际任务和自然中文：方案设计、前端编写、后端编写、工程实现、界面验收、业务测试、用户验收、归档。应明确正在做的是哪个功能、已完成什么、下一步是什么。不要直接粘贴内部状态或门禁编号，不要用内部术语代替业务解释。示例：“维修工工单详情的前端编写已完成，正在验证消息入口；接下来检查权限。”、“测试体系重构的验证已通过，请确认验收并归档。”。本规则不改变阶段门禁、用户确认要求、技术证据或状态文件机器字段。
