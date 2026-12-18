# UI 实现资产

由 sdlc:build 的 B2 核对真实引用，B3 保存证据，B6 完成规范收录。状态按源码事实登记，规范审查状态单列。

| 名称 | 路径 | 复用场景 | 状态 | 规范审查 | 必需用处 |
|---|---|---|---|---|---|
| AuthShell | `repair-web/src/components/auth/AuthShell.vue` | LoginView、ChangePasswordView 真实模板引用 | 已抽离 | auth 历史已审，当前补验见其视觉审查 JSON；候选 docs/pending-specs/AuthShell.md | `template:repair-web/src/views/auth/LoginView.vue; template:repair-web/src/views/auth/ChangePasswordView.vue` |
| AdminLayout | `repair-web/src/views/admin/AdminLayout.vue` | /admin 父路由包裹分类、用户、导入子页面 | 已抽离 | 当前补验见 category/users 视觉审查 JSON；候选 docs/pending-specs/AdminLayout.md | `router-tree:/admin` |

## 登记与检查

- `已抽离` 必填「必需用处」。`template:<仓库相对 Vue 路径>` 要求页面通过 `script setup` 默认导入并在模板渲染，可用相对导入或 `@/`；多条用分号隔开。
- `router-tree:/路径` 要求该父路由挂载组件且有 `RouterView`，并自动覆盖同一路径下所有非重定向子页面。子路由必须静态可解析，不能绕过父布局。
- `未抽离` 与 `已废弃` 填 `—`。新增已抽离组件或补充页面，只改本表，不改 CI。静态检查不代替浏览器回归，也不自动识别业务语义重复。
