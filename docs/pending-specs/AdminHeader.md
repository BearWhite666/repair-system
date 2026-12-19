# AdminHeader 候选规范

AdminLayout 在 RouterView 外常驻挂载。用户、导入与分类共用导航开关、面包屑、ThemeToggle、通知和帮助。

## 尺寸规格

| 区域 | 规则 |
|---|---|
| 管理顶栏 | 顶栏吸顶，高度 h-header。按钮使用 h-touch / w-touch，md 起使用 h-tool / w-tool。小屏隐藏当前页文字。 |

## 状态颜色

| 区域 | 规则 |
|---|---|
| 管理顶栏 | 背景 bg-surface-header，按钮 text-ink-secondary，悬停 bg-surface-sunken，当前页 text-ink-caption。 |

## 交互反馈

| 区域 | 规则 |
|---|---|
| 管理顶栏 | 切页保留按钮顺序和主题，仅更新面包屑与帮助内容。导航开关同步展开状态。通知展示导入任务的加载、空态、结果及失败提示。弹窗复用 AdminDialogHeading。 |
