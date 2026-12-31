---
name: sdlc-workflow
description: 按任务影响推进软件工程工作，包括既有项目维护、新功能、完整项目、分层测试与交付。也用于 sdlc 系列阶段命令和恢复已有项目进度。
---

# 软件工程工作流

**先判定要改变什么，再加载资料。** 报进度用「哪个功能、做完什么、下一步或阻塞」，不拿内部状态编号让用户猜。项目约束看项目自己的 AGENTS.md；以下路径相对工作流根 `.BearWhite/sdlc-workflow/`。

| 任务 | 从哪里开始 |
| --- | --- |
| 查询 | 找到能回答的事实，说明来源；不改文件、不建计划。 |
| 小修 | 边界明确、易回退且不改业务规则。按用户指示改局部，不另设设计评审。 |
| 已有功能维护 | 定义原行为、新行为和不变项；从索引找现有合同，补受影响的设计与验证。 |
| 新功能或重大重构 | 能力、权限、状态、数据边界或跨模块契约改变：先确认当前功能详细设计，再分工实施。 |
| 完整软件工程 | 新建系统或整体重建：调研 → 需求 → 架构 → 各功能详细设计与实施 → 测试 → 用户验收 → 部署与维护。 |

按风险而非行数选；权限、数据迁移、并发一致性、不可逆操作或影响不明，先扩大分析范围。查询和小修默认单人。确需委派时，按任务向用户确认模型与推理强度；已指定的不再问，不擅自更换。边界、交接和审批见[状态与门禁](references/state-and-gates.md)。

**恢复时只读当前项。** 先读 `state.md` 顶部短卡、`feature-index.json` 的对应条目；按需运行 `node <skill>/scripts/business-resource-search.mjs --feature <id> --section <section> [--id <REQ/TC>]`。不知道功能编号时先用资源目录挑选；业务文档和 UI 资源独立检索。只读影响下一步的内容；未解析、跨功能或冲突时再扩大到相应原文。正式检查运行 `node <skill>/scripts/sdlc-check.mjs --summary`：只缩短展示，不缩小检查范围；逐项处理缺口及警告。CI 或定位原因用 `--json`。资源登记一致性由独立 `resource-consistency-check.mjs` 提供，仅校验确定性约束；已接入 `sdlc-check.mjs`，正式交付随原 CI 静态门禁执行，无需再单独重复运行。从目标项目根运行。

只读当次所需协议：

- 立项、恢复/进度：[初始化](commands/sdlc-init.md)、[状态](commands/sdlc-status.md)。
- 确定系统或功能边界：[调研](commands/sdlc-research.md)、[需求](commands/sdlc-requirements.md)、[架构](commands/sdlc-architecture.md)。
- 编写详细设计、实施、验证及交付：[功能实施](commands/sdlc-build.md)。现行详细设计一功能一份；架构只维护系统快照，旧档不动。[产物归属](references/artifact-contracts.md)；查 ID 关系时看[追踪](references/traceability.md)。
- 改界面：[UI 协议](commands/sdlc-ui.md)。界面设计按功能维护在 `design/<feature>/UI设计.md`，按页面查询和更新。按任务检索页面、组件或 Token，不重复查询；组件和 Token 正式优先、未匹配才查候选，第二处真实匹配再晋升，消费减少时同步资产登记。按已确认设计进入实施，页面声明的 [UI 规则](references/ui-engineering/ui-validation.md)随原 SDLC 静态门禁检查，体验由用户在真实入口确认。
- 设计用例、决定复用还是重跑：[测试准则](references/test-criteria.md)。小修不例行跑整套；本地证据不能替代远端必需 CI。确认设计、最终验收、发布授权分别记录。
