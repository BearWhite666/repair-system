# TicketTimeline · 候选规范

当前用途：双端同一真实流转时间轴。实际引用：repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/user/UserOrdersView.vue。

采用同一现有 design.md 的卡片、间距、边框、文字、焦点与亮暗 Token，不复制两套角色样式。1440/768/390/320 可换行，无横向裁切。

数据来自当前授权真实工单及原API，旧V12缺能力不造聊天入口。不以图片/通知跳转代替后端授权，跨账户、工单及页面切换清空本人临时状态。

本次参考 `.BearWhite/sdlc-workflow/build/archive/dispatch/证据/P0原型参考/工单详情.png`、`桌面沟通.png` 及用户21:10确认；逐项隔离实拍/技术证据后审阅，仍待用户接受。

## 尺寸规格

| 项目 | 实装依据 |
| --- | --- |
| TicketTimeline | 复用原 progress-event 的 space-5缩进、space-2节点、原时间/操作者布局。 |

## 状态颜色

| 项目 | 实装依据 |
| --- | --- |
| TicketTimeline | status-off、primary、success 节点；text-caption时间及ink-secondary备注。 |

## 交互反馈

| 项目 | 实装依据 |
| --- | --- |
| TicketTimeline | 按真实日志逆序，保留派单、维修、返修、确认语义；空日志明确，不造状态。 |

## V14 完工资料增量

V14：实际 `REPAIR_COMPLETED` 日志标题显示“完成维修”，每轮有repairEvidence才展示本轮维修说明和现场照片，复用PrivateTicketImage。固定安全备注、操作者、时间顺序及原记录不覆盖。

## 库存用料增量

仅本轮真实完成日志有 materials 快照时，在现有完工资料卡增列“领用备件”：名称、规格、数量、单位。没有用料时不造空区块；各端不重复实现。报修人仅有自己的工单可见范围，不展示价格、全库余量、他人信息；技术检查通过，实际界面待本人验收。
