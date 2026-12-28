# PrivateTicketImage · 候选规范

当前用途：报修照片和聊天图片的认证Blob预览。实际引用：repair-web/src/components/TicketInformation.vue, repair-web/src/components/TicketChatPanel.vue。

采用同一现有 design.md 的卡片、间距、边框、文字、焦点与亮暗 Token，不复制两套角色样式。1440/768/390/320 可换行，无横向裁切。

数据来自当前授权真实工单及原API，旧V12缺能力不造聊天入口。不以图片/通知跳转代替后端授权，跨账户、工单及页面切换清空本人临时状态。

本次参考 `.BearWhite/sdlc-workflow/build/archive/dispatch/证据/P0原型参考/工单详情.png`、`桌面沟通.png` 及用户21:10确认；逐项隔离实拍/技术证据后审阅，仍待用户接受。

## 尺寸规格

| 项目 | 实装依据 |
| --- | --- |
| PrivateTicketImage | 缩略图 h-28 w-40 max-w-full；窄屏保持可点击，弹窗宽 min(720px,92vw)、大图最大70vh。 |

## 状态颜色

| 项目 | 实装依据 |
| --- | --- |
| PrivateTicketImage | 圆角control、line；加载及拒绝明确caption，不展示失效源。 |

## 交互反馈

| 项目 | 实装依据 |
| --- | --- |
| PrivateTicketImage | IntersectionObserver按可见范围通过认证GET Blob；切图/切号/卸载回收URL，绝不使用公开存储链接。 |

## V14 完工资料增量

V14：补实现在共享 TicketTimeline 中真实按每次完工日志的图片元数据进行鉴权预览；仍保留Blob懒加载和回收策略。
