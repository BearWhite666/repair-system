# UI 实现资产

由 sdlc:build 的 B2 核对真实引用，B3 保存证据，B6 完成规范收录。状态按源码事实登记，规范审查状态单列。

| 名称 | 路径 | 复用场景 | 状态 | 规范审查 | 必需用处 |
|---|---|---|---|---|---|
| OrderRow | `repair-web/src/views/user/OrderRow.vue` | 首页与工单摘要 | 已抽离 | 候选 docs/pending-specs/OrderRow.md | `template:repair-web/src/views/user/UserHomeView.vue; template:repair-web/src/views/user/UserOrdersView.vue` |
| AuthShell | `repair-web/src/components/auth/AuthShell.vue` | LoginView、ChangePasswordView 真实模板引用 | 已抽离 | auth 历史已审，当前补验见其UI 验收 JSON；候选 docs/pending-specs/AuthShell.md | `template:repair-web/src/views/auth/LoginView.vue; template:repair-web/src/views/auth/ChangePasswordView.vue` |
| UserImportDialog | `repair-web/src/views/admin/UserImportDialog.vue` | 用户列表与独立导入页共用上传弹窗 | 已抽离 | users §3.1；候选 docs/pending-specs/UserImportDialog.md | `template:repair-web/src/views/admin/UserAdminView.vue; template:repair-web/src/views/admin/UserImportView.vue` |
| UserImportForm | `repair-web/src/views/admin/UserImportForm.vue` | 上传弹窗的 CSV 选取、校验和提交 | 已抽离 | users §3.1；候选 docs/pending-specs/UserImportForm.md | `template:repair-web/src/views/admin/UserImportDialog.vue` |
| UserImportTaskResult | `repair-web/src/views/admin/UserImportTaskResult.vue` | 上传弹窗与历史侧面板共用导入任务结果 | 已抽离 | users §3.1；候选 docs/pending-specs/UserImportTaskResult.md | `template:repair-web/src/views/admin/UserImportForm.vue; template:repair-web/src/views/admin/UserImportView.vue` |
| UserAvatar | `repair-web/src/components/UserAvatar.vue` | 管理端账号与用户列表 | 已抽离 | design.md §8.14，待视觉验收 | `template:repair-web/src/views/admin/AdminLayout.vue; template:repair-web/src/views/admin/UserAdminView.vue` |
| DirectorySelect | `repair-web/src/components/DirectorySelect.vue` | 用户目录的组织筛选、状态筛选、每页条数 | 已抽离 | design.md §8.2；弹层内搜索、焦点与选中标记 | `template:repair-web/src/views/admin/CategoryView.vue; template:repair-web/src/views/admin/UserAdminView.vue` |
| BuildingTreeSelect | `repair-web/src/components/BuildingTreeSelect.vue` | 用户档案楼栋树下拉 | 已抽离 | 候选 docs/pending-specs/BuildingTreeSelect.md | `template:repair-web/src/views/admin/UserAdminView.vue` |
| AdminDialogHeading | `repair-web/src/components/AdminDialogHeading.vue` | 用户管理、导入和管理端通用弹窗标题 | 已抽离 | design.md §8.8，共用图标、标题、说明 | `template:repair-web/src/components/AdminHeader.vue; template:repair-web/src/views/admin/AdminLayout.vue; template:repair-web/src/views/admin/CategoryView.vue; template:repair-web/src/views/admin/UserAdminView.vue; template:repair-web/src/views/admin/UserImportDialog.vue` |
| ThemeToggle | `repair-web/src/components/ThemeToggle.vue` | 管理端顶栏切换明暗主题 | 已抽离 | design.md §8.10，待视觉验收 | `template:repair-web/src/components/AdminHeader.vue; template:repair-web/src/views/user/UserLayout.vue` |
| AdminPage | `repair-web/src/components/AdminPage.vue` | 分类、用户与导入共用页面容器 | 已抽离 | 候选 docs/pending-specs/AdminPage.md | `template:repair-web/src/views/admin/CategoryView.vue; template:repair-web/src/views/admin/UserAdminView.vue; template:repair-web/src/views/admin/UserImportView.vue` |
| AdminHeader | `repair-web/src/components/AdminHeader.vue` | 管理端常驻顶栏 | 已抽离 | 候选 docs/pending-specs/AdminHeader.md | `template:repair-web/src/views/admin/AdminLayout.vue` |
| UserLayout | `repair-web/src/views/user/UserLayout.vue` | 用户端顶栏与底栏 | 已抽离 | 候选 docs/pending-specs/UserLayout.md | `router-tree:/user` |
| AdminLayout | `repair-web/src/views/admin/AdminLayout.vue` | /admin 父路由包裹分类、用户、导入子页面 | 已抽离 | 当前补验见 category/users UI 验收 JSON；候选 docs/pending-specs/AdminLayout.md | `router-tree:/admin` |

## 登记与检查

- `已抽离` 必填「必需用处」。`template:<仓库相对 Vue 路径>` 要求页面通过 `script setup` 默认导入并在模板渲染，可用相对导入或 `@/`；多条用分号隔开。
- `router-tree:/路径` 要求该父路由挂载组件且有 `RouterView`，并自动覆盖同一路径下所有非重定向子页面。子路由必须静态可解析，不能绕过父布局。
- `未抽离` 与 `已废弃` 填 `—`。新增已抽离组件或补充页面，只改本表，不改 CI。静态检查不代替浏览器回归，也不自动识别业务语义重复。

## 组件库用处

登记实际可达页面及项目组件中的每一种外部库 UI 组件，列出全部静态模板用处。Element Plus 可以全局注册后直接用；Iconify 的 Icon 按真实导入和渲染登记。没有用到的规范不占位，不为登记新增包装组件。

| 库 | 组件 | 实际用处 |
|---|---|---|
| `element-plus` | `ElCollapse` | `repair-web/src/views/user/UserHomeView.vue` |
| `element-plus` | `ElCollapseItem` | `repair-web/src/views/user/UserHomeView.vue` |
| `@iconify/vue` | `Icon` | `repair-web/src/views/user/OrderRow.vue; repair-web/src/views/user/UserOrdersView.vue; repair-web/src/components/AdminHeader.vue; repair-web/src/components/AdminDialogHeading.vue; repair-web/src/components/BuildingTreeSelect.vue; repair-web/src/components/DirectorySelect.vue; repair-web/src/components/ThemeToggle.vue; repair-web/src/views/UnavailableWorkspaceView.vue; repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/auth/ChangePasswordView.vue; repair-web/src/views/auth/LoginView.vue; repair-web/src/views/admin/UserImportView.vue; repair-web/src/views/admin/UserImportForm.vue; repair-web/src/views/admin/UserImportTaskResult.vue; repair-web/src/views/user/ReportView.vue; repair-web/src/views/user/UserHomeView.vue; repair-web/src/views/user/UserLayout.vue` |
| `element-plus` | `ElPopover` | `repair-web/src/components/BuildingTreeSelect.vue; repair-web/src/components/DirectorySelect.vue` |
| `element-plus` | `ElAlert` | `repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/user/ReportView.vue` |
| `element-plus` | `ElButton` | `repair-web/src/views/user/UserOrdersView.vue; repair-web/src/components/AdminHeader.vue; repair-web/src/views/UnavailableWorkspaceView.vue; repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/auth/ChangePasswordView.vue; repair-web/src/views/auth/LoginView.vue; repair-web/src/views/admin/UserImportView.vue; repair-web/src/views/admin/UserImportForm.vue; repair-web/src/views/admin/UserImportTaskResult.vue; repair-web/src/views/user/ReportView.vue; repair-web/src/views/user/UserHomeView.vue` |
| `element-plus` | `ElCard` | `repair-web/src/views/admin/UserImportForm.vue` |
| `element-plus` | `ElCheckbox` | `repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/admin/UserImportTaskResult.vue` |
| `element-plus` | `ElDialog` | `repair-web/src/components/AdminHeader.vue; repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/admin/UserImportDialog.vue; repair-web/src/views/user/ReportView.vue` |
| `element-plus` | `ElDrawer` | `repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/admin/UserImportView.vue` |
| `element-plus` | `ElDropdown` | `repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/user/UserLayout.vue` |
| `element-plus` | `ElDropdownItem` | `repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/user/UserLayout.vue` |
| `element-plus` | `ElDropdownMenu` | `repair-web/src/views/admin/AdminLayout.vue; repair-web/src/views/user/UserLayout.vue` |
| `element-plus` | `ElEmpty` | `repair-web/src/views/UnavailableWorkspaceView.vue` |
| `element-plus` | `ElForm` | `repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/auth/ChangePasswordView.vue; repair-web/src/views/auth/LoginView.vue; repair-web/src/views/user/ReportView.vue` |
| `element-plus` | `ElFormItem` | `repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/auth/ChangePasswordView.vue; repair-web/src/views/auth/LoginView.vue; repair-web/src/views/user/ReportView.vue` |
| `element-plus` | `ElInput` | `repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/auth/ChangePasswordView.vue; repair-web/src/views/auth/LoginView.vue; repair-web/src/views/user/ReportView.vue` |
| `element-plus` | `ElPagination` | `repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/admin/UserAdminView.vue; repair-web/src/views/admin/UserImportView.vue; repair-web/src/views/admin/UserImportTaskResult.vue` |
| `element-plus` | `ElProgress` | `repair-web/src/views/admin/UserImportTaskResult.vue` |
| `element-plus` | `ElRadio` | `repair-web/src/views/admin/CategoryView.vue` |
| `element-plus` | `ElRadioGroup` | `repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/user/ReportView.vue` |
| `element-plus` | `ElSkeleton` | `repair-web/src/views/user/UserOrdersView.vue; repair-web/src/views/user/UserHomeView.vue; repair-web/src/views/admin/CategoryView.vue` |
| `element-plus` | `ElSkeletonItem` | `repair-web/src/views/admin/CategoryView.vue` |
| `element-plus` | `ElTag` | `repair-web/src/views/user/UserOrdersView.vue; repair-web/src/views/user/OrderRow.vue; repair-web/src/views/admin/CategoryView.vue; repair-web/src/views/user/ReportView.vue` |
| `element-plus` | `ElTooltip` | `repair-web/src/views/admin/AdminLayout.vue` |
| `element-plus` | `ElOption` | `repair-web/src/views/user/UserOrdersView.vue; repair-web/src/views/user/ReportView.vue` |
| `element-plus` | `ElRadioButton` | `repair-web/src/views/user/ReportView.vue` |
| `element-plus` | `ElSelect` | `repair-web/src/views/user/UserOrdersView.vue; repair-web/src/views/user/ReportView.vue` |
| `element-plus` | `ElUpload` | `repair-web/src/views/user/ReportView.vue` |
| `element-plus` | `ElDatePicker` | `repair-web/src/views/user/UserOrdersView.vue` |
| `element-plus` | `ElConfigProvider` | `repair-web/src/views/user/UserOrdersView.vue` |
检查双向生效：已登记却没渲染会失败，实际渲染但没登记也会失败。原生 HTML、Vue/路由框架内建组件、图标数据及 ElMessage 等编程式服务不计为静态组件。
