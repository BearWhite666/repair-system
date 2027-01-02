---
name: sdlc-workflow
description: 按任务影响选择软件工程入口，适用于已有项目查询和维护、新需求与功能、完整工程、规范和测试设计、CI、验收交付及工作流升级。支持 sdlc 系列命令和自然语言。
metadata:
  version: "3.0.1"
---

# 软件工程工作流

先看项目约束和用户本次目标。以下项目资料相对 `.BearWhite/sdlc-workflow/`，本包链接相对 Skill 入口。**只读本次任务需要的协议和资料。** 进度用自然中文说明功能、实际结果、下一步或阻塞。

## 每次进入

1. 看 `state.md` 首张短卡的「工作流版本」，与本入口的 `metadata.version` 按数字段比较（如 2 等于 2.0.0）。首次新建工程按当前版本初始化。已有项目缺少版本或版本较旧，只加载[适用迁移规则](commands/sdlc-upgrade.md)中与当前工作有关的部分。版本较高或无法判定时可只读核对，避免降级写入。查询不触发迁移，安装 Skill 不修改项目。
2. 按下表进入。直接使用阶段命令也遵循同一入口。按影响和风险判断，不按行数。用户已有明确范围时直接沿用，缺证据时才回查上游。操作授权和确需协作时看[任务边界](references/state-and-gates.md)。

| 本次目标 | 从哪里进入 |
| --- | --- |
| 查询、恢复进度 | [状态](commands/sdlc-status.md)。查证所问事实，不写资料、不启动全局检查。 |
| 局部小修 | 改动可回退、不改变业务约定时直接处理，验证受影响点。无需先初始化、重做设计或生成整套文档。 |
| 已有功能维护 | 从[当前功能设计](commands/sdlc-build.md)和相关调用方确认原行为、新行为、不变项。只迁移和更新受影响的资料。 |
| 新增需求、功能边界未定 | [需求分析](commands/sdlc-requirements.md)。仅在缺少关键证据时补[调研](commands/sdlc-research.md)。只要求需求时止于需求。 |
| 需求明确的新功能或重大重构 | 直接进入[详细设计](commands/sdlc-build.md)。跨模块边界、共享数据或系统约束变化时才补[架构](commands/sdlc-architecture.md)。确认本轮设计后实施。 |
| 全新项目或整个系统重建 | [初始化](commands/sdlc-init.md) → [产品调研](commands/sdlc-research.md) → [需求](commands/sdlc-requirements.md) → [架构与技术调研](commands/sdlc-architecture.md) → [工程规范](commands/sdlc-standards.md) → 适用的[全局 UI](commands/sdlc-ui.md) → [测试策略](commands/sdlc-test.md)与 [CI 设计](commands/sdlc-ci.md) → [按功能设计、实施与交付](commands/sdlc-build.md)。 |
| 专项任务 | 直接使用[工程规范](commands/sdlc-standards.md)、[界面](commands/sdlc-ui.md)、[测试](commands/sdlc-test.md)或 [CI](commands/sdlc-ci.md)对应命令，范围由用户目标决定。 |
| 主动整体迁移 | [升级](commands/sdlc-upgrade.md)。只迁移工程资料，不自行开发新功能或发布。 |

**UI 设计前置硬门禁（优先于小修例外）：** 新页面、整页重构、弹窗/抽屉整体布局重构或改变主要交互方向，哪怕用户明确说“直接改”或附截图，也必须先完整读取 [界面协议](commands/sdlc-ui.md)，执行本轮目标效果图→展示给用户→明确确认→脚本门禁通过→才允许编辑实现代码或分派编码。用户给的旧截图、口头方向同意、已有旧稿、实现后截图均不替代本轮效果图确认。仅明确且不改布局/交互的单点修复（颜色、字号、按钮宽度、间距、隐藏滚动条等）可直接改；与整体重构并列提出时不能借小修跳过门禁。

## 按需定位与交付

已掌握相关原文时直接使用。需要定位时看 `feature-index.json` 的对应条目，或从目标项目根运行 `node <skill>/scripts/resource-catalog.mjs --domain business --list`。按功能、资源类型、章节或编号缩小范围，示例见[状态](commands/sdlc-status.md)。仅涉及界面时查页面、组件和 Token。冲突或未命中时核对相关原文。产物归属见[资料契约](references/artifact-contracts.md)，编号关系见[追踪](references/traceability.md)。

实现业务变更前先按风险选用例，复用已有验证。设计确认、技术通过、用户验收和集成发布授权分别处理。正式完整性检查运行 `node <skill>/scripts/sdlc-check.mjs --summary`，CI 用 `--json`。两者检查范围相同，已含资源一致性和 UI 规则检查，无需重复挂任务。Git 集成仅在用户要求的范围内交给独立的 `git-commit`。
