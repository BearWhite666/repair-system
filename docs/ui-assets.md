# UI 实现资产

由 sdlc:build 的 B2 核对真实引用，B3 保存证据，B6 完成规范收录。状态按源码事实登记，规范审查状态单列。

| 名称 | 路径 | 复用场景 | 状态 | 规范审查 | 必需用处 |
|---|---|---|---|---|---|
| AuthShell | `repair-web/src/components/auth/AuthShell.vue` | LoginView、ChangePasswordView 真实模板引用 | 已抽离 | auth 历史已审，当前补验见其UI 验收 JSON；候选 docs/pending-specs/AuthShell.md | `template:repair-web/src/views/auth/LoginView.vue; template:repair-web/src/views/auth/ChangePasswordView.vue` |
| AdminLayout | `repair-web/src/views/admin/AdminLayout.vue` | /admin 父路由包裹分类、用户、导入子页面 | 已抽离 | 当前补验见 category/users UI 验收 JSON；候选 docs/pending-specs/AdminLayout.md | `router-tree:/admin` |

## 登记与检查

- `已抽离` 必填「必需用处」。`template:<仓库相对 Vue 路径>` 要求页面通过 `script setup` 默认导入并在模板渲染，可用相对导入或 `@/`；多条用分号隔开。
- `router-tree:/路径` 要求该父路由挂载组件且有 `RouterView`，并自动覆盖同一路径下所有非重定向子页面。子路由必须静态可解析，不能绕过父布局。
- `未抽离` 与 `已废弃` 填 `—`。新增已抽离组件或补充页面，只改本表，不改 CI。静态检查不代替浏览器回归，也不自动识别业务语义重复。

## 组件库用处

登记实际可达页面及项目组件中的每一种外部库 UI 组件，列出全部静态模板用处。Element Plus 可以全局注册后直接用；Iconify 的 Icon 按真实导入和渲染登记。没有用到的规范不占位，不为登记新增包装组件。

| 库 | 组件 | 实际用处 |
|---|---|---|
| `@iconify/vue` | `Icon` | `repair-web/src/components/auth/AuthShell.vue; repair-web/src/views/UnavailableWorkspaceView.vue; repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/admin/UserImportView.vue; repair-web/src/views/auth/ChangePasswordView.vue; repair-web/src/views/auth/LoginView.vue` |
| `element-plus` | `ElAlert` | `repair-web/src/views/admin/UserAdminView.vue` |
| `element-plus` | `ElButton` | `repair-web/src/views/UnavailableWorkspaceView.vue; repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/admin/UserImportView.vue; repair-web/src/views/auth/ChangePasswordView.vue; repair-web/src/views/auth/LoginView.vue` |
| `element-plus` | `ElCard` | `repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/admin/UserImportView.vue` |
| `element-plus` | `ElCheckbox` | `repair-web/src/views/admin/UserImportView.vue` |
| `element-plus` | `ElDialog` | `repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/admin/UserAdminView.vue` |
| `element-plus` | `ElDrawer` | `repair-web/src/views/admin/AdminLayout.vue` |
| `element-plus` | `ElDropdown` | `repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/admin/UserAdminView.vue` |
| `element-plus` | `ElDropdownItem` | `repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/admin/UserAdminView.vue` |
| `element-plus` | `ElDropdownMenu` | `repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/admin/UserAdminView.vue` |
| `element-plus` | `ElEmpty` | `repair-web/src/views/UnavailableWorkspaceView.vue` |
| `element-plus` | `ElForm` | `repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/auth/ChangePasswordView.vue; repair-web/src/views/auth/LoginView.vue` |
| `element-plus` | `ElFormItem` | `repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/auth/ChangePasswordView.vue; repair-web/src/views/auth/LoginView.vue` |
| `element-plus` | `ElInput` | `repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/auth/ChangePasswordView.vue; repair-web/src/views/auth/LoginView.vue` |
| `element-plus` | `ElInputNumber` | `repair-web/src/views/admin/CategoryView.vue` |
| `element-plus` | `ElPagination` | `repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/admin/UserImportView.vue` |
| `element-plus` | `ElProgress` | `repair-web/src/views/admin/UserImportView.vue` |
| `element-plus` | `ElRadio` | `repair-web/src/views/admin/CategoryView.vue` |
| `element-plus` | `ElRadioGroup` | `repair-web/src/views/admin/CategoryView.vue` |
| `element-plus` | `ElSkeleton` | `repair-web/src/views/admin/CategoryView.vue` |
| `element-plus` | `ElSkeletonItem` | `repair-web/src/views/admin/CategoryView.vue` |
| `element-plus` | `ElTable` | `repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/admin/UserImportView.vue` |
| `element-plus` | `ElTableColumn` | `repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/admin/UserImportView.vue` |
| `element-plus` | `ElTag` | `repair-web/src/views/admin/CategoryView.vue` |
| `element-plus` | `ElTooltip` | `repair-web/src/views/admin/AdminLayout.vue` |

检查双向生效：已登记却没渲染会失败，实际渲染但没登记也会失败。原生 HTML、Vue/路由框架内建组件、图标数据及 ElMessage 等编程式服务不计为静态组件。
