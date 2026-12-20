# 用户管理 UI 验收

**本轮视觉验收已通过（ACCEPTED）。** 2026-12-19，用户针对 PR #9 的[新建用户弹窗](视觉截图/gate-refresh-20261219-final/admin-users-create-1440.png)与[独立导入页](视觉截图/gate-refresh-20261219-final/admin-users-import-default-1440.png)两张 1440px 截图明确回复“确认”。本次确认仅覆盖这两项布局，历史验收范围保持不变。

上一轮技术复验 **PASS**（历史记录）。用户列表、独立导入与分类页标题对齐。移动端筛选换行，列表内部滚动，导入记录和中断状态可访问。

1440、768、390px 下原问题对应状态的最低边界对比度为 /admin/users 4.07∶1，均达到 3∶1。修复前的测量保留在 [结构化记录](UI验收.json) 的 issues 中。默认输入边框使用明暗主题令牌，成功态使用成功前景色。

[Edge 交互与测量](ui-recheck-browser.json)共 84 张截图，未发现页面横向溢出或未解析的描述引用。采用本地模拟接口，未扩展历史用户验收或 B5 范围。

[基准组件对照](../基准组件对照.md)


## 组件验收

**使用与复用**　按[组件登记表](../../../../../../docs/ui-assets.md)核对项目组件、父路由与嵌套模板。本功能涉及 11 个项目组件；库控件按实际渲染模板核对。

| 组件 | 直接使用位置 | 复用方式与原因 | 规范 |
|---|---|---|---|
| [AdminLayout](../../../../../../repair-web/src/views/admin/AdminLayout.vue) | `/admin/users`、`/admin/users/import` | 直接复用。由 /admin 父路由统一提供侧栏、顶栏和账号操作，子页通过 RouterView 呈现。 | [待收录](../../../../../../docs/pending-specs/AdminLayout.md) |
| UserImportDialog | UserAdminView.vue、UserImportView.vue | 抽离复用。用户列表与独立页共用完整上传弹窗。 | 待收录 docs/pending-specs/UserImportDialog.md |
| UserImportForm | UserImportDialog.vue | 抽离复用。同一上传弹窗负责 CSV 初检与提交。 | 待收录 docs/pending-specs/UserImportForm.md |
| UserImportTaskResult | UserImportForm.vue、UserImportView.vue | 抽离复用。上传结果与历史明细共用查询、轮询、分页和失败筛选。 | 待收录 docs/pending-specs/UserImportTaskResult.md |
| [UserAvatar](../../../../../../repair-web/src/components/UserAvatar.vue) | [UserAdminView.vue](../../../../../../repair-web/src/views/admin/UserAdminView.vue)、[AdminLayout.vue](../../../../../../repair-web/src/views/admin/AdminLayout.vue) | 直接复用。账号、用户列表和确认弹窗通过稳定身份标识保持头像一致。 | [design.md §8.14](../../../../ui/design.md) |
| [AdminDialogHeading](../../../../../../repair-web/src/components/AdminDialogHeading.vue) | [UserAdminView.vue](../../../../../../repair-web/src/views/admin/UserAdminView.vue)、[AdminLayout.vue](../../../../../../repair-web/src/views/admin/AdminLayout.vue)、UserImportDialog.vue | 直接复用。账号弹窗和用户管理弹窗共用图标、标题与说明，共享上传弹窗复用同一标题。 | [design.md §8.8](../../../../ui/design.md) |
| AdminPage.vue | UserAdminView.vue、UserImportView.vue | 直接使用，抽离复用页面间距与标题，按钮由页面插槽提供，无内部组件库控件。四档回归见 evidence/ui/admin-page.md。 | 待收录 docs/pending-specs/AdminPage.md |
| AdminHeader.vue | AdminLayout.vue | 抽离复用。常驻顶栏，嵌套复用 ThemeToggle、AdminDialogHeading。用户与分类切换回归通过，见 evidence/ui/admin-header.md，本轮已复验导入页。 | 待收录 docs/pending-specs/AdminHeader.md |
| [ThemeToggle](../../../../../../repair-web/src/components/ThemeToggle.vue) | [AdminHeader.vue](../../../../../../repair-web/src/components/AdminHeader.vue) | 直接复用。由共享顶栏统一切换并记住明暗主题。 | [design.md §8.10](../../../../ui/design.md) |
| [DirectorySelect](../../../../../../repair-web/src/components/DirectorySelect.vue) | [UserAdminView.vue](../../../../../../repair-web/src/views/admin/UserAdminView.vue) | 直接复用。组织、状态、每页条数和表单选择共用弹层及键盘交互。 | [design.md §8.2](../../../../ui/design.md) |
| [BuildingTreeSelect](../../../../../../repair-web/src/components/BuildingTreeSelect.vue) | [UserAdminView.vue](../../../../../../repair-web/src/views/admin/UserAdminView.vue) | 抽离复用，用户新建与编辑共享同一楼栋树。 | [候选规范](../../../../../../docs/pending-specs/BuildingTreeSelect.md) |

**组件库使用**　按直接渲染的模板列出。同一控件在一个模板内使用多次只列一次。

| 使用模板 | Element Plus | @iconify/vue |
|---|---|---|
| [UserAdminView.vue](../../../../../../repair-web/src/views/admin/UserAdminView.vue) | ElAlert、ElButton、ElCheckbox、ElDialog、ElInput、ElPagination | Icon |
| UserImportView.vue | ElButton、ElDrawer、ElPagination | Icon |
| UserImportDialog.vue | ElDialog | — |
| UserImportForm.vue | ElButton、ElCard | Icon |
| UserImportTaskResult.vue | ElButton、ElCheckbox、ElPagination、ElProgress | Icon |
| [DirectorySelect.vue](../../../../../../repair-web/src/components/DirectorySelect.vue) | ElPopover | Icon |
| [BuildingTreeSelect.vue](../../../../../../repair-web/src/components/BuildingTreeSelect.vue) | ElPopover | Icon |
| [AdminDialogHeading.vue](../../../../../../repair-web/src/components/AdminDialogHeading.vue) | — | Icon |
| [AdminLayout.vue](../../../../../../repair-web/src/views/admin/AdminLayout.vue) | ElButton、ElDialog、ElDrawer、ElDropdown、ElDropdownItem、ElDropdownMenu、ElTooltip | Icon |
| AdminHeader.vue | ElButton、ElDialog | Icon |
| [ThemeToggle.vue](../../../../../../repair-web/src/components/ThemeToggle.vue) | — | Icon |

**待收录**　共享上传弹窗、CSV 表单及任务结果的实际使用已登记，候选模板暂不升版。

**回归结果**　用户列表、独立导入与分类页标题对齐。移动端筛选换行，列表内部滚动，导入记录和中断状态可访问。 组件登记和静态引用检查通过。完整用例、测量和自动化输出见 [UI验收.json](UI验收.json) 的 pages、automation 和 reuse。

### 弹窗背景宽度定向复测

- 实际保留滚动条的 Edge（1440px）复现打开列设置表格缩窄 15px；修复后开关前后宽度和右边界一致，背景滚动仍锁定。6 项浏览器回归全部通过。
- [本轮浏览器证据](modal-width-20261219-browser.json) · [自动化与缺陷复现结论](../../../../evidence/ui/modal-width-20261219.json)

### 组织与楼栋定向回归（2026-12-19）

- 院系／部门按身份分开、旧值保留、同名楼栋按路径定位。桌面和手机已通过；浏览器使用模拟目录，部署需校方数据。
- [本轮浏览器证据](profile-catalogs-20261219-browser.json)

### 人员身份和权限角色区分

编辑身份以只读标签显示在学工号旁；权限角色单独成区，归属与位置保留原逻辑。桌面及移动端已验证相同权限、不同身份的编辑场景。不变更数据库、接口和权限规则。[本轮浏览器报告](profile-role-20261219-browser.json)。

### 学工号只读展示

编辑页以可复制的纯文本展示，不渲染输入框或接收编辑；新建显示自动生成提示。员工／学生身份标签仍只读。[定向浏览器截图和验证](profile-readonly-20261219-browser.json)，8 项浏览器回归通过。

### 楼栋目录弹层防裁切

1024×520 短窗口中复现展开长列表后越过弹窗边界。修复后桌面、移动端与短窗口均通过菜单边界及内部滚动检查，搜索框不会随列表滚动。见 [本轮截图与测量](../../../../evidence/ui/building-popup-20261219.json)。

### 用户列表表头复选框复测

- 全选勾与部分选中横线均以复选框中心定位。全选、取消全选和逐行勾选行为保持不变。
- 旧样式下定位点偏左 2px、偏上 5px；修复后全选和部分选中对齐断言通过。用户列表浏览器回归 9 项通过，另已通过前端静态检查、单元测试和构建。
- 技术证据：`.BearWhite/sdlc-workflow/evidence/ui/user-table-checkbox-20261219.json`。复用关系、组件尺寸和主题规范未变。

### 批量导入记录入口复测

- 导入记录以描边链接放在用户管理工具栏，与批量导入同高同圆角；键盘进入后定位并聚焦历史标题。上传弹窗只处理本次，终态仍先保留本次明细，再提供查看全部记录入口。
- 四种视口及 320px 工具栏浏览器检查通过；组件和使用方关系不变。截图：`.BearWhite/sdlc-workflow/build/archive/users/证据/视觉截图/import-history-link-20261219`；技术证据：`.BearWhite/sdlc-workflow/evidence/ui/import-history-link-20261219.json`。

### 编辑用户关闭叉居中复测

- 四个屏宽测量叉号与圆形按钮的水平、垂直中心差，均小于 0.5 CSS px；同时验证右上角关闭和底部取消。
- 截图：`.BearWhite/sdlc-workflow/build/archive/users/证据/视觉截图/edit-close-center-20261219`；技术证据：`.BearWhite/sdlc-workflow/evidence/ui/edit-close-center-20261219.json`。

## 独立导入页改版

- 记录优先，右侧抽屉显示任务进度与结果；关闭回到原位置。移动端用记录卡片，上传弹窗不重做。
- [本轮浏览器证据](import-history-redesign-final-20261219-browser.json)与[检查摘要](../../../../evidence/ui/import-history-redesign-final-20261219.json)。

## 新建用户宽屏三列

- 桌面 640px、平板两列、手机一列。正常桌面权限角色和保存可见；极窄及短窗口只滚动字段。编辑和批量导入不变。
- [本轮浏览器与检查摘要](../../../../evidence/ui/create-user-wide-20261219.json)。

## progress 共享入口复核
仅工单子路由、用户布局、回执和资产登记有增量。保留原验收范围和截图。已检查角色守卫单测、用户端四档页面、管理分类入口和用户管理布局回归。未重跑真实登录写操作。
