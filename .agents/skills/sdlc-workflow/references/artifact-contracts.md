# 产物契约

## 目的

定义 `sdlc-workflow` 各阶段产物的目录、必备章节、ID 前缀、权威归属与交叉引用规则。模板是骨架，本文件是约束；两者冲突时以本文件为准。

## 运行时根目录

目标项目根下 `.BearWhite/sdlc-workflow/`。所有产物、状态与证据都放在这里；不写目标项目的其他目录，除非是代码实施本身。

```text
.BearWhite/sdlc-workflow/
├── state.md
├── traceability.md
├── research/调研报告.md
├── requirements/需求规格.md
├── requirements/flows/<feature>/业务流程图.<源格式>
├── requirements/flows/<feature>/业务流程图.svg
├── requirements/flows/<feature>/边界流程图.<源格式>
├── requirements/flows/<feature>/边界流程图.svg
├── requirements/flows/<feature>/异常流程图.<源格式>
├── requirements/flows/<feature>/异常流程图.svg
├── requirements/flows/<feature>/异常子流程-<nn>.<源格式>
├── requirements/flows/<feature>/异常子流程-<nn>.svg
├── architecture/架构设计.md
├── architecture/接口文档.md
├── architecture/数据库表.md
├── architecture/功能实现索引.md
├── architecture/diagrams/*.<源格式>
├── architecture/diagrams/*.svg
├── ui/design.md
├── ui/UI-UX-Pro-Max决策记录.md
├── tests/测试计划.md
├── build/<feature-id>/功能设计.md
├── build/<feature-id>/测试报告.md
├── build/<feature-id>/diagrams/*.<源格式>
├── build/<feature-id>/diagrams/*.svg
├── build/<feature-id>/证据/UI验收.md
├── build/<feature-id>/证据/视觉截图/*.png
├── build/<feature-id>/证据/（测试证据）
└── build/archive/<feature-id>/
    ├── 功能设计.md
    ├── 测试报告.md
    ├── diagrams/
    ├── 功能归档.md
    └── 证据/
```

- 一个功能只有一份当前设计 `功能设计.md`，保留流程、文件、类/算法增量、§3.1 前端 UI 增量，以及接口/表/测试的设计视图（§5/§6/§7）；接口/表维护视图在 `architecture/接口文档.md`、`architecture/数据库表.md`，测试维护视图在 `tests/测试计划.md`，内容与功能设计对应小节一致。没有单独的详细设计文档。
- `ui/design.md` 只写项目级设计标准：Token、组件规范（含已批准新增组件）、§9.1 全局布局规则、动效；不写具体页面布局。
- 页面级布局决策写在 `build/<feature>/功能设计.md` §3.1。
- Pro Max 的所有查询与决策追加到 `ui/UI-UX-Pro-Max决策记录.md`；其他文档只引用。
- 有实际 UI 影响时，视觉门的当前结论、问题状态与证据索引由 `build/<feature>/证据/UI验收.json` 定义，字段见 `references/ui-engineering/ui-evidence.md`。`UI验收.md` 保存组件验收、当前差异说明和用户反馈，并引用当前 JSON；适用截图保存渲染证据。
- 测试计划在 `tests/测试计划.md` 中按模块/功能往下写，慢慢补全；每个功能的执行结果写 `build/<feature>/测试报告.md`，不写全局测试报告、不建缺陷台账。
- `architecture/功能实现索引.md` 是跨功能定位表：每个功能一行，指向类/算法、接口、数据库、测试增量的所在文档。
- 架构目录只放跨功能图（上下文、包图、部署）；功能专属图放 `build/<feature-id>/diagrams/`，PNG 预览与功能设计 `.md` 同级，随功能归档一起移动。
- 项目级 UI 资产清单与候选组件规范按需放 `docs/ui-assets.md`、`docs/pending-specs/`；归属见 `references/ui-engineering/asset-sop.md`。 `docs/ui-assets.md` 是已抽离资产的必需用处权威来源，§3.1 及视觉证据只引用和核对，不维护第二份强制清单。

> `<源格式>` 由渲染器决定：`.puml`、`.mmd`、`.drawio`、`.excalidraw` 等；没有独立源格式时，SVG 即源文件。图名与 SVG/PNG 产物名固定。

## ID 前缀

| 前缀 | 含义 | 权威产物 | 示例 |
|---|---|---|---|
| `INS-` | 用户调研洞察 | `research/调研报告.md` | `INS-001` |
| `CMP-` | 竞品 | `research/调研报告.md` | `CMP-001` |
| `OSS-` | 开源项目 | `research/调研报告.md` | `OSS-001` |
| `ARC-` | 架构调研 | `research/调研报告.md` | `ARC-001` |
| `REQ-` | 功能需求 | `requirements/需求规格.md` | `REQ-auth-01` |
| `AC-` | 验收标准 | `requirements/需求规格.md` | `AC-auth-01` |
| `NFR-` | 非功能需求 | `requirements/需求规格.md` | `NFR-auth-01` |
| `FLW-` | 流程节点 | 三张纵向流程图源文件与需求规格 | `FLW-auth-business-01` |
| `PKG-` | 包 | `architecture/架构设计.md` | `PKG-auth-01` |
| `CLS-` | 类 | `build/<feature>/功能设计.md` | `CLS-auth-01` |
| `API-` | 接口 | `build/<feature>/功能设计.md` §5（设计视图）/ `architecture/接口文档.md`（维护视图） | `API-auth-01` |
| `MOD-` | 模块间接口 | `architecture/接口文档.md` / `architecture/架构设计.md` | `MOD-auth-01` |
| `TBL-` | 数据表 | `build/<feature>/功能设计.md` §6（设计视图）/ `architecture/数据库表.md`（维护视图） | `TBL-auth-01` |
| `TC-` | 测试用例 | `tests/测试计划.md` | `TC-auth-U-01` |

## 命名规则

- **feature slug**：`REQ-`、`AC-`、`NFR-`、`PKG-`、`CLS-`、`API-`、`MOD-`、`TBL-`、`TC-` 尽量共用同一个 feature slug，便于按 slug 做覆盖检查。
- `REQ-<feature>-<nn>`、`AC-<feature>-<nn>`、`NFR-<feature>-<nn>` 的 `<nn>` 两位数字。
- `TC-<feature>-<level>-<nn>`，`level` 取 `U`（单元）、`P`（包间）、`I`（接口）、`S`（系统，含 E2E）、`A`（验收）。历史 `TC-*-E-*` 保留原 ID，层级按 `S` 计；新增 E2E 用例用 `TC-*-S-*`。
- 跨功能或全局项可用 `NFR-global-<nn>`、`TC-global-<level>-<nn>`；必须在文本中写明覆盖的 `REQ-` 或 `NFR-`。
- ID 一旦分配不复用；删除的 ID 在 `traceability.md` 标为 retired，不重新分配给别的对象。
- 历史 `ALG-`（2026-12 前算法调研）保留原 ID，不参与新覆盖检查；新调研用 `ARC-`，不再新增 `ALG-`。
- 架构图、包图与功能级实现图都保留可编辑源文件；源格式随渲染器（`.puml`/`.mmd`/`.drawio` 等；没有独立源格式时 SVG 即源），SVG/PNG 是渲染产物；改图先改源文件，不手改 SVG/PNG。

## 单一权威

| 事实 | 唯一权威 |
|---|---|
| 用户痛点、竞品、开源项目、架构调研 | `research/调研报告.md` |
| 功能行为、验收标准、非功能指标 | `requirements/需求规格.md` |
| 流程节点与三视图 | `requirements/flows/<feature>/` 的纵向流程图源文件（规范见 `references/diagram-standards.md`） |
| 架构、包、部署 | `architecture/架构设计.md` |
| 接口契约与增量（设计视图） | `build/<feature-id>/功能设计.md` §5 |
| 接口契约与增量（维护视图） | `architecture/接口文档.md`；与设计视图内容一致 |
| 表结构与增量（设计视图） | `build/<feature-id>/功能设计.md` §6 |
| 表结构与增量（维护视图） | `architecture/数据库表.md`；与设计视图内容一致 |
| 功能增量的定位（类/算法/接口/数据库/测试） | `architecture/功能实现索引.md` |
| 功能级实现图（认证链路、类协作等） | `build/<feature>/diagrams/` 的源文件；架构目录只放跨功能图 |
| UI Token、组件规范、全局布局规则、交互状态 | `ui/design.md` |
| Pro Max 查询与采纳/不采纳决策 | `ui/UI-UX-Pro-Max决策记录.md`（追加式） |
| 页面级布局与页面合同 | `build/<feature>/功能设计.md` §3.1 |
| 视觉门当前结论与证据索引 | `build/<feature>/证据/UI验收.json` |
| 视觉分析与审查历史 | `build/<feature>/证据/UI验收.md` 与截图 |
| 类字段/方法、算法增量 | `build/<feature-id>/功能设计.md` |
| 测试增量、覆盖准则与用例挑选方法（设计视图） | `build/<feature-id>/功能设计.md` §7 |
| 测试增量、用例与执行计划（维护视图） | `tests/测试计划.md`；与设计视图内容一致 |
| 测试结果 | `build/<feature-id>/测试报告.md` |
| 当前阶段、审批、断点 | `state.md` |
| ID 关系与覆盖 | `traceability.md` |
| 单个功能的设计、实施与归档 | `build/<feature-id>/功能设计.md`、`build/archive/<feature-id>/` |

其他产物只能引用，不得复制定义。发现同一事实出现两处定义时，先确定权威，另一处改为引用。

## 必备章节

- `research/调研报告.md`：用户调研、竞品调研、开源项目调研、架构调研、来源台账、证据等级。
- `requirements/需求规格.md`：背景与核心亮点、功能清单、逐功能输入输出与纵向流程图三视图、验收标准、非功能需求。
- `architecture/架构设计.md`：系统上下文、包图与依赖规则、部署形态、功能实现索引入口。
- `architecture/接口文档.md`：通用约定、按功能的 API 增量（方法/路径、鉴权、请求/响应、错误码、来源 AC）。
- `architecture/数据库表.md`：按功能的表增量（列、类型、约束、索引、迁移文件）。
- `architecture/功能实现索引.md`：功能、类/算法增量、接口增量、数据库增量、测试增量、状态。
- `ui/design.md`：Token、组件规范（含已批准新增组件）、§9.1 全局布局规则、交互状态、动效；不写页面布局档案。
- `ui/UI-UX-Pro-Max决策记录.md`：按日期/阶段/方面的查询、候选、决策、理由、落点；只追加。
- `build/<feature-id>/功能设计.md`：功能简述与 AC、实现流程、文件增量（含 §3.1 前端 UI 增量）、类/算法增量；§5 接口设计视图、§6 数据库设计视图、§7 测试增量设计视图。
- `build/<feature-id>/证据/UI验收.md` 按[验收模板](../assets/templates/UI验收.md)记录组件使用、复用、待收录规范、回归结果、基准对照、AI 调整、用户反馈及自动验证和遗留链接。组件明细与 `UI验收.json` 的 `reuse` 一致，FAIL 也必填。
- `tests/测试计划.md`：范围与层级、测试准则与辅助方法、层级选择、取值与测试预言、按模块/功能推进、环境与数据、进入退出条件、用例表（含设计依据）、覆盖目标、失败处理。
- `build/<feature-id>/测试报告.md`：执行摘要、结果表、覆盖情况、遗留与风险、结论、证据索引。
- `build/archive/<feature-id>/功能归档.md`：设计基线、改动摘要、测试证据、适用的 UI 验收、复查结论、完成状态。仅工程变更的影响和门禁证据写 §3.1 与测试报告。

## 交叉引用

- `INS-`/`CMP-`/`OSS-`/`ARC-` → `REQ-` 或 `architecture/架构设计.md`：需求规格在功能清单中写明来源；架构调研结论在架构设计中引用。
- `REQ-` → `AC-`：每个 REQ 至少一个 AC；AC 文本必须可观察、可复核。
- `AC-` → `TC-`：每个 AC 至少一个 TC；TC 写明覆盖的 AC ID，并写设计依据（覆盖准则/辅助方法→具体准则）。
- `NFR-` → 验证方法 → `TC-`：每个 NFR 有指标、目标、测量方法，并至少一个 TC 或验证步骤。
- `REQ-` → `PKG-`/`CLS-`/`API-`/`MOD-`/`TBL-`：每条 REQ 至少映射到一个设计元素。
- `REQ-` → 功能设计/接口文档/数据库表/测试计划：接口设计视图在功能设计 §5、维护视图在接口文档；数据库设计视图在 §6、维护视图在数据库表；类/算法在 §4；测试增量设计视图在 §7、维护视图在测试计划。
- `REQ-`/`AC-` → UI：功能设计 §3.1 的页面合同写明覆盖的 REQ/AC；`design.md` 不写页面映射。
- `REQ-` → 功能实现索引：每个功能的增量能被定位到上述文档的具体小节。
- `REQ-`/`NFR-` → `TC-` → 证据：`build/<feature>/测试报告.md` 逐条给出结果与证据路径。
- UI 决策 → `ui/UI-UX-Pro-Max决策记录.md`：`design.md`、功能设计 §3.1、UI 验收只引用，不复制。

## 功能级构建契约

- 一次只允许一个功能处于实施中；`state.md` 的 `当前功能` 只写一个 feature slug。
- 写代码前必须有 `build/<feature-id>/功能设计.md`，有 UI 时含 §3.1，且用户明确确认。
- 用户确认后，功能设计复制到 `build/archive/<feature-id>/功能设计.md` 作为实施基线。
- 把功能设计 §5/§6 同步到 `architecture/接口文档.md`、`architecture/数据库表.md`（维护视图，内容必须一致）；把 §7 同步到 `tests/测试计划.md`；在 `architecture/功能实现索引.md` 登记该功能一行。
- 前端实施只消费 `design.md` 的 Token 与 §8 组件；新增组件先进 `docs/pending-specs/`，视觉门通过后才收录。
- 有 UI 的功能必须过视觉门：按基准图和技术证据验证，关键设计有人确认；新记录用 JSON v2。
- 实施并复查通过后，`build/archive/<feature-id>/` 必须包含 `功能设计.md`、`测试报告.md`、`功能归档.md`、适用的 UI 验收、diff、测试证据与复查结论；索引状态改为「已归档」。
- 未完成归档的功能不计完成，不得进入下一功能。
- 功能设计过大时按类/接口拆分；仍过大时拆成子功能或增量，不直接开工。

## 检查器约定

`scripts/sdlc-check.mjs` 按以下顺序检查：

1. `state.md` 与 `traceability.md` 存在且可解析。
2. 当前阶段及之前阶段的必备产物存在；lean 跳过的阶段有记录。
   - 阶段顺序：`init` → `research` → `requirements` → `architecture` → `ui` → `build`。
   - 需求阶段按 REQ 的 feature slug 检查 `requirements/flows/<feature>/` 下的业务、边界、异常三张图。
   - 源格式识别顺序：`.puml` → `.mmd` → 其他/无独立源。
   - `.puml`：业务图有 `start`/`stop`；边界图另有 `if (`、`then ([是])`、`else ([否])`；异常图另有 `(*)`、`-[dashed]->`。
   - `.mmd`：有 `flowchart`/`graph`；异常图有 `-.->`；边界图有判断节点与 `[是]`/`[否]`。
   - 其他/无独立源：校验 SVG 根、`viewBox` 与 `FLW-` ID；若 SVG 带 `flow-*` 标记，按内部 SVG 契约严格校验。
   - 三张图都必须包含至少一个业务 `FLW-<feature>-business-` 节点 ID；边界图另有边界 ID，异常图另有异常 ID。
   - 架构阶段检查 `architecture/架构设计.md`、`architecture/接口文档.md`、`architecture/数据库表.md`、`architecture/功能实现索引.md` 存在。
   - UI 阶段检查 `ui/design.md` 与 `ui/UI-UX-Pro-Max决策记录.md` 存在；`design.md` 出现「页面布局档案」时给 GAP（应迁到功能设计 §3.1）。
3. ID 格式合法；引用的 ID 能在产物中找到。
4. REQ 有 AC；AC 有 TC；NFR 有验证方法与 TC；REQ 有设计元素映射。
5. `build/` 下每个功能有 `功能设计.md`、`测试报告.md`、归档基线与 `功能归档.md`；功能设计 §3.1 记录本次 UI 影响判断，有产品 UI 影响时检查对应证据；`architecture/功能实现索引.md` 有对应功能行；`tests/测试计划.md` 存在。
6. UI 资产路径、当前功能 JSON 结论、截图尺寸与哈希、源码快照、组件登记、参考对比、用户确认和问题处理按 `ui-evidence.md` 校验。所有已实施功能缺 JSON 均为 GAP，`--ui-only` 供 CI 严格独立检查。
7. 输出 `[OK]`、`[GAP]`、`[WARN]` 与汇总；有 GAP 时退出码非 0。

检查器校验结构、覆盖、流程标记及 UI 审查证据，不自行判断页面视觉语义、业务语义与测试准则选择是否正确；语义由阶段门禁、`references/test-criteria.md`、`references/ui-engineering/ui-validation.md` 与用户确认负责。

- 按功能推进测试计划时，未展开功能的 AC/NFR 可能暂时显示 GAP；归档前必须清零。
- 迁移矩阵放 `tests/测试迁移矩阵.json`，逐例保存原标题、参数、TC、断言定位、风险、保留或迁移去向和可核验的证据状态。本项目运行 `node scripts/check-test-inventory.mjs` 核验。
- 检查器不校验「覆盖准则/辅助方法」的分层；该口径由 `references/test-criteria.md` 与 `sdlc:build` 出口检查负责。
- 检查器只核对证据和门禁，AI 和人负责设计取舍。
