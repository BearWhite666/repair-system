# TicketChatEntry · 候选规范

当前用途：双端联系人及权威工单未读入口。实际引用：repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/user/UserOrdersView.vue。

采用同一现有 design.md 的卡片、间距、边框、文字、焦点与亮暗 Token，不复制两套角色样式。1440/768/390/320 可换行，无横向裁切。

数据来自当前授权真实工单及原API，旧V12缺能力不造聊天入口。不以图片/通知跳转代替后端授权，跨账户、工单及页面切换清空本人临时状态。

本次参考 `.BearWhite/sdlc-workflow/build/archive/dispatch/证据/P0原型参考/工单详情.png`、`桌面沟通.png` 及用户21:10确认；逐项隔离实拍/技术证据后审阅，仍待用户接受。

## 尺寸规格

| 项目 | 实装依据 |
| --- | --- |
| TicketChatEntry | flex全宽，rounded-control；space-3图标/内容与尾部箭头，长名字换行。 |

## 状态颜色

| 项目 | 实装依据 |
| --- | --- |
| TicketChatEntry | bg-surface/line，hover-row；真实未读红徽标与数字、读屏标记。 |

## 交互反馈

| 项目 | 实装依据 |
| --- | --- |
| TicketChatEntry | 点击打开指定已授权工单聊天，旧无chatAvailable不显示；未读由本人unread接口。 |
