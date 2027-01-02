# TicketChatPanel · 候选规范

当前用途：双端同一工单聊天面板、分页、发送、签名已读。实际引用：repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/user/UserOrdersView.vue。

采用同一现有 design.md 的卡片、间距、边框、文字、焦点与亮暗 Token，不复制两套角色样式。1440/768/390/320 可换行，无横向裁切。

数据来自当前授权真实工单及原API，旧V12缺能力不造聊天入口。不以图片/通知跳转代替后端授权，跨账户、工单及页面切换清空本人临时状态。

本次参考 `.BearWhite/sdlc-workflow/build/archive/dispatch/证据/P0原型参考/工单详情.png`、`桌面沟通.png` 及用户21:10确认；逐项隔离实拍/技术证据后审阅，仍待用户接受。

## 尺寸规格

| 项目 | 实装依据 |
| --- | --- |
| TicketChatPanel | 桌面原右栏内，历史约52vh独立滚动；手机单栏按视口填充，发送区不与原底栏重叠。 |

## 状态颜色

| 项目 | 实装依据 |
| --- | --- |
| TicketChatPanel | 自己消息primary/on-primary、对侧primary-subtle/ink-secondary；错误danger-fg、焦点沿用Token。 |

## 交互反馈

| 项目 | 实装依据 |
| --- | --- |
| TicketChatPanel | 单票分页和首未读、真实读签名、失败保留草稿和幂等UUID；会话切换/失权清缓存。返回同工单，图片预览共用PrivateTicketImage。 |

### 2027-01-02 手机端联动

双角色手机模式全屏、真实关联工单可返回、双方头像和气泡、固定输入区。保留原服务端授权、图片、分页与已读处理。 本轮手机视觉待用户最终验收。
