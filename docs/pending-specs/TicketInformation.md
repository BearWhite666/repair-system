# TicketInformation · 候选规范

当前用途：双端授权工单位置、分类、描述、原照片、报修人及时间。实际引用：repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/user/UserOrdersView.vue。

采用同一现有 design.md 的卡片、间距、边框、文字、焦点与亮暗 Token，不复制两套角色样式。1440/768/390/320 可换行，无横向裁切。

数据来自当前授权真实工单及原API，旧V12缺能力不造聊天入口。不以图片/通知跳转代替后端授权，跨账户、工单及页面切换清空本人临时状态。

本次参考 `.BearWhite/sdlc-workflow/build/archive/dispatch/证据/P0原型参考/工单详情.png`、`桌面沟通.png` 及用户21:10确认；逐项隔离实拍/技术证据后审阅，仍待用户接受。

## 尺寸规格

| 项目 | 实装依据 |
| --- | --- |
| TicketInformation | 按 auto/minmax 两列信息、gap-x-4/5、gap-y-3；窄屏照片一列，宽屏两列。 |

## 状态颜色

| 项目 | 实装依据 |
| --- | --- |
| TicketInformation | caption标签、ink正文、line分隔；图片加载/失败明确，缺字段不伪造内容。 |

## 交互反馈

| 项目 | 实装依据 |
| --- | --- |
| TicketInformation | 只展示授权返回的原始报修数据，图由PrivateTicketImage读取；旧缺照片则省略。 |
