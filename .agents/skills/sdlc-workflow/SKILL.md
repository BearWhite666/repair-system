---
name: sdlc-workflow
description: 软件工程阶段命令工具。用户说 sdlc:init / sdlc:status / sdlc:research / sdlc:requirements / sdlc:architecture / sdlc:ui / sdlc:build 时，按对应阶段协议执行；覆盖调研、需求规格、架构设计、UI 设计、按功能编码与分层测试，以及独立的前端 UI 验收和组件复用核对，带产物契约、追踪链与阶段门禁。不适用于单点问答、无方案取舍的机械操作与一次性脚本。
---

# sdlc-workflow

**独立改动的文档核对**：即使只修一个组件、后端文件或已归档功能，也先找到对应功能和已确认约定，按实际影响同步文档。只恢复既有行为的小修不必重走完整功能流程。交付时列出更新的文档，或简述不需要更新的原因。判断规则见 [独立改动的文档核对](references/state-and-gates.md#独立改动的文档核对)。

**设计 Token 门禁**：以 `design.md` 决定受管的设计属性和例外；实际视觉值只定义在集中式 Token 文件。组件和页面引用对应语义变量，工具类和组件库通过统一映射消费，不重新定义同名变量。实施中修改样式时同步规则；视觉核验将 Stylelint 或项目等效检查接入 CI 和样式证据，覆盖该项目用到的样式入口，确认违规会失败。格式化或仅检查色值不等于覆盖其他 Token。 本项目的项目级口径见 `.BearWhite/sdlc-workflow/ui/token-gate.md`，使用 `npm run stylelint -- --ignore-disables`（repair-web）和 `node scripts/check-ui-token-styles.mjs`（仓库根目录）。

## Overview

把「调研 → 需求 → 架构设计 → UI → 按功能编码与测试」做成一条带产物契约和追踪链的工程流水线。每个阶段由用户通过 `sdlc:*` 命令进入，Agent 用单决策点对话推进，阶段基线经用户确认后冻结，下游只读上游冻结产物。

本 skill 是标准 Agent Skills 包，不依赖特定 IDE、插件格式或宿主专有 API。同一份目录可安装到 Codex、ZCode、Claude Code 等支持 `SKILL.md` 的宿主；宿主差异见 `references/host-compatibility.md`。

## 命令表

| 命令 | 协议文件 | 前置 | 主要产物 |
|---|---|---|---|
| `sdlc:init` | `commands/sdlc-init.md` | 无 | `state.md`、`traceability.md`、`tests/测试计划.md`（空模板） |
| `sdlc:status` | `commands/sdlc-status.md` | `state.md` | 状态与缺口报告 |
| `sdlc:research` | `commands/sdlc-research.md` | init | `research/调研报告.md`（用户/竞品/开源项目/架构四块） |
| `sdlc:requirements` | `commands/sdlc-requirements.md` | 调研冻结或 lean 记录跳过 | `requirements/需求规格.md`、每功能三张纵向流程图 SVG |
| `sdlc:architecture` | `commands/sdlc-architecture.md` | 需求冻结 | `architecture/架构设计.md`、`接口文档.md`、`数据库表.md`、`功能实现索引.md` 与跨功能图 |
| `sdlc:ui` | `commands/sdlc-ui.md` | 需求与架构设计冻结；技术栈声明可读取或可补全 | `ui/design.md`、`ui/UI-UX-Pro-Max决策记录.md`、Token 定义文件 |
| `sdlc:build` | `commands/sdlc-build.md` | 架构设计、UI 基线与测试计划就绪 | `build/<feature-id>/功能设计.md`（含 §3.1）、`测试报告.md`、UI 验收证据、代码、测试、`build/archive/<feature-id>/` |

命令是 skill 内的阶段入口，不是宿主专有斜杠命令。宿主支持原生命令时，可把 `commands/*.md` 作为薄适配；核心逻辑仍在 skill 内。

## 功能模块

| 模块 | 职责 | 主要资源 |
|---|---|---|
| 命令入口与状态机 | 路由 `sdlc:*`，读 state 与上游产物，维护断点 | `SKILL.md`、`commands/`、`references/state-and-gates.md` |
| 产物契约与追踪链 | ID、权威文档、覆盖检查、缺口报告 | `references/artifact-contracts.md`、`references/traceability.md`、`scripts/sdlc-check.mjs` |
| 调研与需求 | 用户/竞品/开源项目/架构调研、需求规格、纵向流程图三视图、验收与 NFR | `commands/sdlc-research.md`、`commands/sdlc-requirements.md`、`references/diagram-standards.md`、`assets/templates/调研报告.md`、`assets/templates/需求规格.md` |
| 架构与 UI 设计 | 架构设计（上下文/包/部署）、接口文档、数据库表、功能实现索引；UI 设计体系与全局布局规则 | `commands/sdlc-architecture.md`、`commands/sdlc-ui.md`、`references/ui-engineering/`、`assets/ui-engineering/` |
| 编码、测试与归档 | 功能设计（含 §3.1 前端 UI 增量）、视觉门、测试计划增量、按功能测试报告、代码与测试、归档 | `commands/sdlc-build.md`、`references/test-criteria.md`、`references/ui-engineering/ui-validation.md`、`assets/templates/功能设计.md`、`assets/templates/测试计划.md`、`assets/templates/测试报告.md`、`assets/templates/功能归档.md` |

## 全程硬规则

1. **状态门禁**：每个阶段先读 `.BearWhite/sdlc-workflow/state.md` 和上游产物；上游未冻结不进入下游。`sdlc:status` 只读。
2. **单决策点**：每轮只问一个关键问题；不把多个决策打包成清单；能从上游产物或用户材料确认的不再问。
3. **单一权威**：每类事实只在一个产物中定义，其他产物用 ID 引用；禁止同一事实多文档各写一份。
4. **追踪链**：所有 ID 全局唯一；上游必须有下游引用；检查器失败不得进入下一阶段。
5. **阶段冻结**：阶段基线经用户明确确认且检查器通过后冻结；未确认只算草稿；冻结后下游只读。
6. **功能级推进**：`sdlc:build` 一次只做一个功能；功能设计未确认不写代码；功能设计确认后归档为实施基线；视觉门与测试通过、用户确认后才补齐归档；未完成归档不进入下一功能。
7. **证据**：完成结论必须附文件内容、diff、命令输出、截图或对话确认；不接受「已实现」「应该可以」。
8. **依赖与降级**：Node.js ≥ 18、宿主文件读写与命令执行是硬依赖；`ui-ux-pro-max` 在 UI 相关环节必用，缺失时推荐安装，用户拒绝则按 `references/ui-engineering/pro-max.md` 记录降级；截图执行器不可用时按 `references/ui-engineering/ui-validation.md` 处理；不得静默跳过或伪造结论。
9. **宿主无关**：阶段协议、模板、检查器不写宿主专有语法；宿主差异集中在 `references/host-compatibility.md`。
10. **前端 UI 与组件验收**。§3.1 先查复用、声明用处与参考页，实施时同步实现登记和候选规范。每次前端 UI 验收（含独立维护、复验和 FAIL）都按[组件资产协议](references/ui-engineering/asset-sop.md)核对实际使用、复用和新增，按[证据协议](references/ui-engineering/ui-evidence.md)填写 `UI验收.md` 的「组件验收」及 `UI验收.json` 的 `reuse`。组件、自动化、设计对照和用户确认分别核验；凡有产品 UI 影响，`--ui-only` 通过后才进入正式测试与归档。 UI 源码快照不得将 .github/workflows/** 或 .agents/skills/sdlc-workflow/scripts/ui-check.mjs 纳入 sources；CI 命令完整性走独立项目检查，页面检查器走自身回归测试，不能用 UI 截图指纹替代验证门禁。真实 UI 影响按路由与组件关系验证，工程变更按影响证据和检查器回归验证。
11. **自然语言进度**：状态更新、转阶段、等待确认、缺口和最终交付均向用户描述实际工作和待完成事项。内部子阶段编号仅供状态文件和检查器读取，不照抄到用户可见的汇报。
    **面向用户的表达规范**：项目内部编号（例如 B1–B6、U/P/I/S、TC 等）是状态机、诊断、追踪及内部证据的键，必须保留，不能用作用户可见的阶段名称、标题、选项、进度提问、确认问句或交付汇报。除非用户明确要求查看内部编号，始终把它们转换成实际任务和自然中文：方案设计、前端编写、后端编写、工程实现、界面验收、业务测试、用户验收、归档。应明确正在做的是哪个功能、已完成什么、下一步是什么。不要直接粘贴内部状态或门禁编号，不要用内部术语代替业务解释。示例：“维修工工单详情的前端编写已完成，正在验证消息入口；接下来检查权限。”、“测试体系重构的验证已通过，请确认验收并归档。”。本规则不改变阶段门禁、用户确认要求、技术证据或状态文件机器字段。
12. **默认不提交**：不自动提交、推送或创建 PR；用户明确要求时才走 `git-commit`。

## 运行时目录

目标项目根下 `.BearWhite/sdlc-workflow/`：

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

项目组件及库控件的实际使用登记在 `docs/ui-assets.md`。未收录的可复用组件按[候选规范模板](assets/ui-engineering/候选组件.md)写入 `docs/pending-specs/<组件名>.md`。验收使用 [UI 验收模板](assets/templates/UI验收.md)。

`requirements/flows/<feature>/` 的 `<feature>` 用需求规格中的 feature slug；每个功能目录下放业务、边界、异常三张纵向流程图的可编辑源文件、SVG 与同名 PNG 预览；复杂异常按需增加 `异常子流程-<nn>.<源格式>` 与 `.svg`/`.png`。

`<源格式>` 由渲染器决定（`.puml`、`.mmd`、`.drawio` 等；没有独立源格式时 SVG 即源文件）。画图前按 `references/diagram-renderers.md` 解析：宿主 UML/图表 skill 优先，没有则内部 SVG；选择写入 `state.md` 的「图表渲染器」。

`.BearWhite/` 是否提交由目标项目用户决定；被 `.gitignore` 忽略时跳过，流程不阻塞。

## 调用方式

- **Codex**：技能目录放在 `~/.agents/skills/` 或项目 `.agents/skills/`；用 `/skills` 或 `$sdlc-workflow` 选中后输入 `sdlc:init`。Codex 已弃用自定义 prompts，不要使用旧 `/prompts:` 机制。
- **ZCode**：技能目录放在 `~/.agents/skills/` 或项目 skill 目录；从 skill 选择器选中后输入 `sdlc:init`。
- **其他 Agent Skills 宿主**：按宿主约定放置整个 `sdlc-workflow/` 目录，选中 skill 后输入阶段命令。
- **原生斜杠命令宿主**：可把 `commands/*.md` 复制到宿主命令目录作为薄入口；命令文件不写宿主专有语法，共享资源仍以已安装的 skill 目录为准。

详细安装路径与兼容性验证见 `references/host-compatibility.md`。

## 资源索引

- `commands/sdlc-init.md` — 初始化状态与追踪链
- `commands/sdlc-status.md` — 只读状态与缺口报告
- `commands/sdlc-research.md` — 调研阶段协议（用户/竞品/开源项目/架构）
- `commands/sdlc-requirements.md` — 需求规格阶段协议
- `commands/sdlc-architecture.md` — 架构设计阶段协议
- `commands/sdlc-ui.md` — UI 设计阶段协议（设计体系 + 全局布局规则）
- `commands/sdlc-build.md` — 按功能编码、视觉门与测试阶段协议
- `references/artifact-contracts.md` — 产物目录、ID、权威文档与交叉引用规则
- `references/test-criteria.md` — 测试准则与辅助方法：三族覆盖准则、取值/预言、模块化测试计划
- `references/diagram-renderers.md` — 图表渲染能力解析：宿主 skill 优先，缺失时内部 SVG
- `references/diagram-standards.md` — 纵向流程图三视图的符号、边界融合、异常下钻与审图规则
- `references/traceability.md` — 追踪链格式、覆盖规则与检查器约定
- `references/state-and-gates.md` — 状态机、冻结、功能级门禁与 full/lean
- `references/host-compatibility.md` — Codex / ZCode / 其他宿主的安装与调用
- `references/ui-engineering/` — UI 设计体系、全局布局、Pro Max、组件资产与视觉门协议
- `assets/templates/` — 各阶段产物模板
- `assets/ui-engineering/` — 设计风格模板、项目指令模板、Storybook 模板
- `scripts/find-diagram-skill.mjs` — 扫描项目/用户级 skill，输出候选图表渲染器
- `scripts/ui-screenshot.mjs` — 项目内 Playwright/Puppeteer 截图执行器
- `references/ui-engineering/ui-evidence.md` — 结构化 UI 证据字段、CI 用法和历史迁移
- `scripts/ui-check.mjs` — UI 资产、截图快照与视觉结论检查
- `scripts/sdlc-check.mjs` — 机械检查器（Node ≥ 18，零依赖，支持 `--ui-only` / `--strict-ui`）

## 自检

- 是否先读 state 与上游产物，再决定能否进入当前阶段？
- 是否每轮只推进一个决策点，且未确认项没有写成默认？
- 是否只在一个权威产物中定义事实，其他位置用 ID 引用？
- 阶段基线是否在用户确认且检查器通过后才冻结？
- 画图前是否按 `references/diagram-renderers.md` 解析渲染器（宿主 skill 优先，缺失时内部 SVG），并把选择写入 `state.md`？
- 需求三视图是否按纵向流程图方法绘制（业务图正常主路径、边界图菱形融合、异常图虚线触发与子流程）？
- 调研是否覆盖用户、竞品、开源项目、架构四块，且来源台账与证据等级齐全？
- 架构设计是否只写上下文/包/部署，没有滑入类字段、接口 schema、表列或测试用例？
- UI 阶段是否由用户确认技术栈、组件库与图标方案；Pro Max 必查点是否执行并记录；`design.md` 是否只写项目级标准、没有页面布局档案？
- 功能设计是否含流程、文件、类/算法、§3.1 前端 UI 增量与接口/表/测试设计视图；接口文档/数据库表/测试计划的维护视图是否与功能设计对应小节同步？
- 前端是否使用项目 Token 并通过风格、单元和浏览器测试？是否按基准图对照且关键设计取得用户反馈与确认？
- 每条 TC 是否写明设计依据、具体输入/步骤、期望与证据；有序域是否用了上点/内点/离点？
- `sdlc:build` 是否一次只做一个功能，且功能设计确认、基线归档、视觉门与测试通过、归档补齐后才进入下一功能？
- 完成结论是否都有可复核证据？
- 是否避免了宿主专有语法与静默降级？

## 本项目执行配置

项目使用本目录完整协议，不依赖用户全局安装。内部阶段标记和判定见[状态门](references/state-and-gates.md#build-子阶段)。有产品 UI 影响时遵循[视觉核验](references/ui-engineering/ui-validation.md)，仅工程变更在功能设计 §3.1 和测试报告留影响判断、输入和门禁验证，沿用历史验收的原范围。测试按[分层准则](references/test-criteria.md#执行分层与触发)分别验证并记录。项目 Vue 引用核验入口为 `node scripts/check-ui-reuse.mjs`；CI 完整性入口为 `node scripts/check-ui-ci.mjs`，检查器反例须纳入 Node 回归。
