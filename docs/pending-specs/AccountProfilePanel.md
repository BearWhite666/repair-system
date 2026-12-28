# AccountProfilePanel · 候选规范

三角色本人资料、联系方式与头像共用表单。真实使用：repair-web/src/views/profile/PersonalCenterView.vue。

## 尺寸规格

| 项目 | 当前实现 |
|---|---|
| 联系方式布局 | sm 起双列，以下单列；父容器窄屏 p-4、md 起 p-page |
| 头像/保存操作 | 窄屏使用 min-h-touch，桌面回归系统按钮默认高度 |

## 状态颜色

| 项目 | 当前实现 |
|---|---|
| 默认卡片 | bg-surface、border-line、辅助标题 text-ink-caption |
| 上传/保存错误 | text-danger-fg；系统消息区别成功、预览暂不可用和失败 |

## 交互反馈

| 项目 | 当前实现 |
|---|---|
| 头像 | PNG/JPG，最大 2 MiB，成功后用本人的鉴权 Blob 预览 |
| 联系方式 | 字段未变不允许保存；保存失败保留输入，手机号/邮件可清空；账号身份四项只读 |
