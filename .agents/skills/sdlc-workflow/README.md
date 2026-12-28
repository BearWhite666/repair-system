# sdlc-workflow

软件工程阶段命令工具：用 `sdlc:*` 命令进入调研、需求、架构设计、UI、按功能编码与测试，产物带契约、追踪链与阶段门禁。标准 Agent Skills 包，同一份目录可用于 Codex、ZCode、Claude Code 等宿主。

## 目录结构

```text
sdlc-workflow/
├── SKILL.md
├── README.md
├── commands/
│   ├── sdlc-init.md
│   ├── sdlc-status.md
│   ├── sdlc-research.md
│   ├── sdlc-requirements.md
│   ├── sdlc-architecture.md
│   ├── sdlc-ui.md
│   └── sdlc-build.md
├── references/
│   ├── artifact-contracts.md
│   ├── test-criteria.md
│   ├── diagram-renderers.md
│   ├── diagram-standards.md
│   ├── traceability.md
│   ├── state-and-gates.md
│   ├── host-compatibility.md
│   └── ui-engineering/
│       ├── ui-design-system-baseline.md
│       ├── design-system-prompt.md
│       ├── layout-prompts.md
│       ├── pro-max.md
│       ├── ui-validation.md
│       └── asset-sop.md
├── assets/
│   ├── templates/
│   │   └── *.md
│   └── ui-engineering/
│       ├── project-instructions-template.md
│       ├── design-md-templates/
│       ├── storybook-templates/
└── scripts/
    ├── find-diagram-skill.mjs
    ├── ui-screenshot.mjs
    ├── ui-check.mjs
    └── sdlc-check.mjs
```

## 安装

把整个 `sdlc-workflow/` 目录复制到宿主的 skill 目录；不要只复制 `SKILL.md` 或单个命令文件。

| 宿主 | 全局目录 | 项目目录 |
|---|---|---|
| Codex | `~/.agents/skills/` | `.agents/skills/` |
| ZCode | `~/.agents/skills/` | 按 ZCode 当前版本的 skill 目录约定 |
| Claude Code | `~/.claude/skills/` | `.claude/skills/` |
| CodeBuddy | 按宿主约定 | `.codebuddy/skills/` |

安装后重启或重新加载宿主会话，确保技能被发现。宿主差异见 `references/host-compatibility.md`。

## 调用

选中 `sdlc-workflow` skill，然后输入阶段命令：

```text
sdlc:init
sdlc:research
sdlc:requirements
sdlc:architecture
sdlc:ui
sdlc:build
sdlc:status
```

在 Codex 中可用 `/skills` 或 `$sdlc-workflow`；在 ZCode 中从 skill 选择器选中。阶段命令是 skill 内入口，不依赖宿主斜杠命令。

## 命令与前置

| 命令 | 前置 | 产物 |
|---|---|---|
| `sdlc:init` | 无 | `state.md`、`traceability.md`、`tests/测试计划.md`（空模板） |
| `sdlc:status` | `state.md` | 状态与缺口报告 |
| `sdlc:research` | init | `research/调研报告.md`（用户/竞品/开源项目/架构） |
| `sdlc:requirements` | 调研冻结或 lean 跳过 | `requirements/需求规格.md`、每功能三张纵向流程图（可编辑源文件 + SVG/PNG） |
| `sdlc:architecture` | 需求冻结 | `architecture/架构设计.md`、`接口文档.md`、`数据库表.md`、`功能实现索引.md` 与跨功能图 |
| `sdlc:ui` | 需求与架构设计冻结；技术栈可读取或可补全 | `ui/design.md`、`ui/UI-UX-Pro-Max决策记录.md`、Token 定义文件 |
| `sdlc:build` | 架构、UI 基线与测试计划就绪 | 功能设计（含 §3.1）、UI 验收、测试报告、代码、测试、归档 |

## 用户可见沟通

**面向用户的表达规范**：项目内部编号（例如 B1–B6、U/P/I/S、TC 等）是状态机、诊断、追踪及内部证据的键，必须保留，不能用作用户可见的阶段名称、标题、选项、进度提问、确认问句或交付汇报。除非用户明确要求查看内部编号，始终把它们转换成实际任务和自然中文：方案设计、前端编写、后端编写、工程实现、界面验收、业务测试、用户验收、归档。应明确正在做的是哪个功能、已完成什么、下一步是什么。不要直接粘贴内部状态或门禁编号，不要用内部术语代替业务解释。示例：“维修工工单详情的前端编写已完成，正在验证消息入口；接下来检查权限。”、“测试体系重构的验证已通过，请确认验收并归档。”。本规则不改变阶段门禁、用户确认要求、技术证据或状态文件机器字段。

## 运行时产物

目标项目根 `.BearWhite/sdlc-workflow/`。主要文件：

- `state.md`、`traceability.md`
- `research/调研报告.md`
- `requirements/需求规格.md` 与每功能三张纵向流程图（可编辑源文件 + SVG/PNG）
- `requirements/flows/<feature>/异常子流程-<nn>.<源格式>` + SVG/PNG（按需）
- `architecture/架构设计.md`、`architecture/接口文档.md`、`architecture/数据库表.md`、`architecture/功能实现索引.md`、`architecture/diagrams/`
- `ui/design.md`、`ui/UI-UX-Pro-Max决策记录.md`
- `tests/测试计划.md`
- `build/<feature-id>/功能设计.md`（含 §3.1）、`build/<feature-id>/测试报告.md`、`build/<feature-id>/diagrams/`、`build/<feature-id>/证据/UI验收.md`、`证据/UI验收.json` 与 `证据/视觉截图/`
- `build/archive/<feature-id>/`

接口、表与测试各有两份同源视图：设计看功能设计 §5/§6/§7，维护代码/测试看 `architecture/接口文档.md`、`architecture/数据库表.md`、`tests/测试计划.md`；两处内容一致。

`.BearWhite/` 是否提交由目标项目用户决定。

## 调研四块

`research/调研报告.md` 只写四块，不写算法调研：

1. 用户调研：目标人群、痛点假设、访谈记录与归纳（`INS-`）。
2. 竞品调研：功能、交互、优缺点、定价（`CMP-`）。
3. 开源项目调研：仓库、许可证、活跃度、可复用部分、风险（`OSS-`）。
4. 架构调研：问题、候选方案、质量属性影响、取舍（`ARC-`）。

## UI 阶段

`sdlc:ui` 只定项目级标准：

1. 识别技术栈，用户确认组件库与图标方案（给 2–3 个候选，不替用户选）。
2. 必查 `ui-ux-pro-max --design-system`；按方面决策并追加到 `ui/UI-UX-Pro-Max决策记录.md`。
3. 写 `ui/design.md`：Token、组件规范（含已批准新增组件）、§9.1 全局布局规则、动效。
4. 必查 `--domain ux`，写页面壳、栅格、断点与布局模式库。
5. 页面级布局不写进 `design.md`，留给功能设计 §3.1。

新增组件：先写 `docs/pending-specs/<组件名>.md`，实现并通过视觉门后才收录到 `design.md` §8；实现资产登记在 `docs/ui-assets.md`。

## 功能级编码

`sdlc:build` 一次只做一个功能，按以下流程推进：

1. **设计**：生成功能设计，有 UI 时含 §3.1 页面合同、布局决策、组件清单、Pro Max 引用与视觉验证计划；用户确认后归档实施基线。
2. **实施**：后端按功能设计；前端只消费 `design.md` Token 与组件；查 `--stack` 并记录决策。
3. **视觉核验**。有实际产品 UI 影响时按[验收模板](assets/templates/UI验收.md)记录组件使用、复用、实际库控件、待收录规范及回归结果，与 [JSON v2](references/ui-engineering/ui-evidence.md) 的 `reuse` 同步，失败时仍保留明细。自动化、基准对照和关键设计确认分别核验。
4. **分层测试**：单元、隔离集成、真实系统旅程与适用专项各自存证；工程改动的影响判断写入 `测试报告.md`。
5. **用户复查**：用户对关键任务与设计反馈，AI 给具体差异及改法。
6. **归档**：补齐归档、索引状态、组件规范收录与资产登记。

## 图表渲染

画图前按 `references/diagram-renderers.md` 解析渲染器：

1. 运行 `node scripts/find-diagram-skill.mjs`，扫描项目级/用户级 skill 中的 UML/图表能力；
2. 有合适 skill 就按它的流程生成源文件与 SVG/PNG；
3. 没有则降级到内部 SVG 实现；
4. 选择写入 `state.md` 的「图表渲染器」，同一阶段保持一致。

## 测试准则

`tests/测试计划.md` 与功能设计同节奏、按功能增量推进。覆盖准则只取三类：

- 输入空间划分（ISP）：特征→块→简单覆盖→完全组合/单一选择/结对。
- 图覆盖：控制流（节点/边/对边/主路径/简单方法/完全方法/完全路径）；数据流（定义/使用/定义-使用路径）。
- 逻辑覆盖：谓词/子句/组合/有效子句/RACC/RICC/CACC/GACC/GICC。

等价类划分、边界值分析、判定表、场景法是黑盒测试方法；状态机、活动/旅程、调用/依赖是模型测试；变异/故障注入、风险/AC、经验法是测试策略。它们都不是覆盖准则，不能冒充第四类覆盖。取值用边界值分析的上点/内点/离点；多条件规则用判定表；流程用场景/模型测试。

详见 `references/test-criteria.md` 与 `assets/templates/测试计划.md`。

## 分档

- `full`：所有阶段都执行。
- `lean`：可跳过调研、架构设计的可选产物；有前端 UI 时不可跳过 UI；需求验收、功能设计、测试追踪不可省。跳过项必须在 `state.md` 记录理由。

## 依赖

- `ui-ux-pro-max`（UI 相关环节必用；缺失时推荐安装，用户拒绝则记录降级）。
- Node.js ≥ 18（检查器与截图脚本）。
- 宿主文件读写与命令执行能力。
- SVG 渲染或截图能力（需求三视图审图、UI 视觉门）。
- 第二意见可选，仅在用户要求时启用。

缺能力时按 `references/host-compatibility.md` 与 `references/ui-engineering/` 的降级策略处理并记录，不静默跳过。

## 检查器

```bash
node scripts/sdlc-check.mjs --root <项目根>
node scripts/sdlc-check.mjs --root <项目根> --ui-only
node --test scripts/ui-check.test.mjs
```

检查 state/traceability、阶段必备产物、REQ→AC→TC、NFR→验证方法、REQ→设计元素、纵向流程图源文件构造（按 `.puml`/`.mmd`/SVG 自动识别）、接口文档/数据库表骨架、UI 产物与 Pro Max 记录、功能设计/测试报告/归档状态与功能实现索引。有 GAP 时退出码非 0。UI 检查覆盖组件资产路径、当前审查结论、三档状态截图及源码哈希、自动化结果、阻断问题和接受记录，详见 `references/ui-engineering/ui-evidence.md`。`--ui-only` 可接入项目现有 CI，独立严格校验 UI 证据。所有已实施功能与归档严格要求 JSON，无历史豁免。检查器不自行判断业务与视觉语义；测试准则/辅助方法的口径由 `references/test-criteria.md` 与 `sdlc:build` 出口检查负责。

## 限制

- 不替代项目管理、部署运维与 CI/CD。
- 不自动提交、推送或创建 PR。
- 不编造用户访谈、竞品功能、开源项目事实或架构结论。
- 不一次性生成整个项目；编码按功能推进。
- 测试计划按功能增量推进，不一次性生成全量 TC；未展开功能只留路线图。
- 不承诺每个宿主都有原生斜杠命令；原生命令只做可选薄适配。
- 视觉门不能替代真实用户研究；它只拦截明显的模板感与质量问题。
