---
description: sdlc:status — 只读报告当前阶段、缺失产物、追踪链缺口与下一步命令。
---

# sdlc:status

## 目的

只读检查项目状态，告诉用户当前在哪、缺什么、下一步该执行哪个命令。本命令不写任何文件。

## 前置

- 读取 `state.md`、`traceability.md` 与现有产物。
- 读取 `references/state-and-gates.md`、`references/traceability.md`。

## 步骤

1. 读取 `<项目根>/.BearWhite/sdlc-workflow/state.md`。
   - 不存在：报告「未初始化」，建议执行 `sdlc:init`；不自行创建。
2. 读取 profile、当前阶段、当前功能、跳过阶段、图表渲染器、下一步命令。
3. 运行检查器：
   ```bash
   node <skill目录>/scripts/sdlc-check.mjs --root <项目根>
   ```
4. 汇总：
   - 当前阶段与状态；
   - 已冻结基线；
   - 图表渲染器（未选择时提示画图前先解析）；
   - 缺失产物；
   - 追踪链 GAP；
   - 当前功能与归档状态；
   - 待定项；
   - 下一步命令。
5. 发现产物与 state 不一致时，指出冲突，交用户决策；不静默修正。

## 产物

- 对话中的状态报告；不写文件。

## 出口检查

- 报告包含当前阶段、缺口、下一步命令。
- 未修改任何文件。
- 检查器输出已如实转述，未隐藏 GAP。

## 失败与阻断

- state 缺失：建议 `sdlc:init`，不自动创建。
- 检查器不可运行：报告 Node 或脚本问题，不给虚假状态。
- 状态冲突：停止并交用户决策。
