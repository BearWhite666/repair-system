# MobileWorkspaceTabs · 候选规范

报修人与维修工共用底部导航，唯一我入口。真实使用：repair-web/src/views/user/UserLayout.vue、repair-web/src/views/admin/AdminLayout.vue。

## 尺寸规格

| 项目 | 当前实现 |
|---|---|
| 可点击区域 | min-h-touch，图标 h-6 w-6，支持底部系统安全区 |
| 页面宽度 | 报修/维修父布局决定底栏的显示和内容 |

## 状态颜色

| 项目 | 当前实现 |
|---|---|
| 当前路由 | text-link + aria-current；其他标签 text-ink-secondary |
| 底栏 | bg-surface、border-line，亮暗随系统主题 |

## 交互反馈

| 项目 | 当前实现 |
|---|---|
| 角色可见性 | 只渲染父布局按真实角色和资格提供的链接，不伪造值班入口 |
| 移动个人中心 | 只在底栏显示一个“我”；聊天输入布局保留其原边界 |
