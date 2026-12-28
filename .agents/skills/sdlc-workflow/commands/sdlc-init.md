---
description: sdlc:init — 初始化 .BearWhite/sdlc-workflow 状态与追踪链，选择 full 或 lean 档。
---

# sdlc:init

## 目的

在目标项目建立 `.BearWhite/sdlc-workflow/` 运行时目录，创建 `state.md` 与 `traceability.md`，选择 `full` 或 `lean` 档，并把下一步命令指向调研。

## 前置

- 当前目录是目标项目根，或用户明确给出项目根。
- 读取 `references/artifact-contracts.md`、`references/state-and-gates.md`。
- 检查 `.BearWhite/sdlc-workflow/` 是否存在。

## 沟通范式

本轮只问一个决策点：`full` 还是 `lean`。若目录已存在，先报告归属判断，再问是否继续；不静默覆盖。

## 步骤

1. 检查 `.BearWhite/sdlc-workflow/`。
   - 不存在：创建 `research/`、`requirements/flows/`、`architecture/diagrams/`、`ui/`、`tests/`、`build/archive/`。
   - 存在且可确认是本工具产物：读取 `state.md`，报告当前阶段，询问是否从断点继续。
   - 存在但归属不明：停止，列出冲突文件，交用户决定；不覆盖。
2. 问用户选择 `full` 或 `lean`。说明差异：lean 可跳过调研、架构设计的可选产物；有前端 UI 时不可跳过 UI 阶段，没有 UI 时才能记录跳过；需求验收、功能设计、测试追踪不可省。
3. 用 `assets/templates/state.md` 创建 `state.md`，填写项目名、profile、当前阶段 `init`、当前功能「无」、跳过阶段「无」、图表渲染器「未选择」、下一步命令 `sdlc:research`。
4. 用 `assets/templates/traceability.md` 创建 `traceability.md`，保留 ID 规则与空矩阵。
5. 用 `assets/templates/测试计划.md` 创建 `tests/测试计划.md`，填写项目名与日期；后续由各功能设计的 §7 测试增量合并。
6. 运行检查器：
   ```bash
   node <skill目录>/scripts/sdlc-check.mjs --root <项目根>
   ```
   读取 GAP；init 阶段不应有阶段产物缺口。
7. 用自然语言说明已完成的初始化、待确认的档位与下一步命令；用户确认后完成初始化。内部状态编号仅写入需读取它的状态字段。

## 产物

- `.BearWhite/sdlc-workflow/state.md`
- `.BearWhite/sdlc-workflow/traceability.md`
- `.BearWhite/sdlc-workflow/tests/测试计划.md`（空模板，按功能增量维护）

## 出口检查

- 两个文件存在且可读。
- profile 已记录，用户已确认。
- 目录归属明确，未覆盖非本工具产物。
- 检查器无 init 阶段 GAP。

## 失败与阻断

- 目录不可写：停止并报告，不宣称初始化完成。
- 归属不明：停止，交用户决策。
- Node 缺失：停止并给安装指引；不用人工目检替代检查器。
- 用户未选择 profile：停在 init，只问一句确认。
