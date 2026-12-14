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

- 架构工作文档：`architecture/架构设计.md`（系统上下文、包图、部署、关键决策）与 `architecture/guardrails.md`（跨功能约束与绿黄红闸门）。
- 功能设计：`build/<feature>/功能设计.md`，一个功能只有这一份设计文件，是该功能流程、类与算法、接口、数据库、测试增量的唯一事实源；模板由 `sdlc:build` 从 skill 的 `assets/templates/功能设计.md` 生成，项目内不单独维护模板。
- `build/` 只放当前功能与归档：旧模型产物（`功能实施计划.md`、旧工作副本）放 `build/legacy/<feature>/`，只读；完成的功能放 `build/archive/<feature>/`，不与当前功能混放。
- `architecture/legacy/概要设计.md` 与 `detail/legacy/详细设计.md` 已冻结为历史参考，不再增量更新；新功能不写单独详细设计文档。
- 历史文档与历史图统一放 `legacy/`；根目录只放当前工作文档与当前图。UI 历史预览放 `ui/legacy/`，历史调研/方案放 `docs/legacy/`。
- 架构图源与矢量放 `architecture/diagrams/`（历史 `architecture/legacy/diagrams/`）；功能专属图放 `build/<feature>/diagrams/`，`.png` 预览与对应 `.md` 同级，随功能归档。架构目录只放跨功能图（上下文、包图、部署）。
- 图表源文件格式为 `.puml`/`.svg`/`.mmd`；改图先改源文件，不手改 SVG/PNG。
- 同一事实只写一处：接口/表/类细节进功能设计，架构设计只写跨功能结构。
- 需求文档已有业务/边界/异常流程图；功能设计只写实现流程，不重画需求流程图。
- 每个功能完成后归档到 `build/archive/<feature>/`；每 3–5 个功能刷新一次架构设计快照。