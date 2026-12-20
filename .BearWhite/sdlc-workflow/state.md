# sdlc-workflow 状态

- 项目: 校园报修工单与调度平台
- profile: full
- 当前阶段: build
- 当前功能: 无
- 当前子阶段: B6
- UI 证据协议: 2
- 当前进度: auth、category、users、report、progress 已归档。production 联调和列表冷启动性能仍需上线前复核。
- 跳过阶段: 无
- 图表渲染器: plantuml skill（本地 JAR）
- 下一步命令: sdlc:build

## 阶段状态

| 阶段 | 状态 | 基线产物 | 审批 | 备注 |
|---|---|---|---|---|
| init | frozen | state.md / traceability.md | 已确认 full | 使用项目内 .agents/skills/sdlc-workflow |
| research | frozen | research/调研报告.md | 2026-11-30 原基线确认 | 新增开源/架构资料为迁移补充，不改变既有业务取舍 |
| requirements | frozen | requirements/需求规格.md | 2026-12-07 原基线确认，users 后续修订见正文 | 19 个功能，源图/SVG/PNG 各 57 |
| architecture | frozen | architecture/架构设计.md、接口文档.md、数据库表.md、功能实现索引.md | 原基线确认 | 设计视图与维护视图同次同步 |
| ui | frozen | ui/design.md、ui/UI-UX-Pro-Max决策记录.md | 2026-12-07 原基线确认 | 页面布局只写功能设计 §3.1 |
| build | in_progress | build/archive/progress/功能设计.md | 用户已复查 | progress B6 已归档；未启动下一功能 |

## 待定项

- progress 冷启动首批 608–609ms 高于 500ms；实际部署与性能复核留在上线清单。

## 断点

- 最后完成: progress B6，「我的工单」已按用户复查归档。
- 下一步动作: 确认 Git 交付方式；后续功能须经用户选择再开始。
