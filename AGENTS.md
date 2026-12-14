## 全局架构

- 当前项目使用的前端框架为：Vue 3 SPA
- 当前项目使用的 UI 组件库为：Element Plus
- 当前项目的图标方案为：外部组件库
- 图标方案明细为：`@iconify/vue`
- 当前项目使用的 CSS 方案为：Tailwind CSS
- 本项目的设计规范资产位于：`.BearWhite/sdlc-workflow/ui/design.md`
- 本项目的 CSS 配置文件位于：`repair-web/tailwind.config.ts`（与 `repair-web/src/styles/tokens.css`）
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
- 功能设计：`build/<feature>/功能设计.md`，保留流程、文件、类/算法增量，以及接口/数据库/测试的设计视图（§5/§6/§7）；设计评审只看功能设计。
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