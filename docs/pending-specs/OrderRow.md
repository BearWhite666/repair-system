# OrderRow 工单摘要
## 尺寸规格
| 项目 | 约定 |
|---|---|
| 工单摘要 | 用户首页最近报修、我的工单列表直接复用。内边距上下 16px，左右 12px，桌面左右 20px。分类图标 24px，360px 以下隐藏。标题单行截断，时间不收缩。 |
## 状态颜色
| 项目 | 约定 |
|---|---|
| 工单摘要 | 默认 surface，悬停 row-hover，选中 row-selected 配 3px primary 内侧线。状态标签遵循 design.md §8.5，待处理 warning、已完成 success、待确认 info、其余 primary。 |
## 交互反馈
| 项目 | 约定 |
|---|---|
| 工单摘要 | 键盘 Tab 聚焦，Enter 进入详情，列表保留筛选。空错与加载由父页面处理。
 |


## 维修任务列表扩展

WorkerTasksView 实际复用同一个 OrderRow，传入 worker/context destination；默认报修路由、筛选、时间和样式不变。维修行以真实工单标题、位置、状态和新任务提示为摘要，选中态沿用原 row-selected / primary，移动窄屏保留可点行并隐藏次要图标，完成维修动作仅在授权详情。点击列表只导航，不自动标通知已读；通知精确跳转仍由共享 store 依据授权目标结果处理。

## P2 增量

P2 双端状态标签右上显示当前授权工单的独立聊天未读数；原派单新任务提示及状态保留，点击详情不清聊天未读。

## V14 完工资料增量

V14：仅维修工行在真实 `emergencyPhase=ALERT` 时用独立 danger-fg 紧凑文字标识“险情仍未解除”，ROUTING/REVIEW 用次级文字；不与聊天红点、状态标签和新任务文字合并。

## 维修工分组列表增量

维修工行内边距为 12px，含位置及报修时间，窄屏可换行。选中行沿用 row-selected 和 primary 内侧线，control 圆角及键盘焦点环；组内分隔线由调用页提供。险情标识在右侧，ALERT 使用 danger-bg / danger-fg，ROUTING / REVIEW 使用 soft / text-secondary，原工单状态标签同时可见。非险情状态使用既有 Element Plus 标签类型，已派单使用 info。
