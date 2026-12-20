# 故障分类与角色工作区 UI 验收

2026-12-19 技术复验 **PASS**。分类列表和用户管理共用标题与导航。窄屏操作区换行，创建、冲突与确认弹窗可操作。角色入口三档共 18 项通过。

1440、768、390px 下原问题对应状态的最低边界对比度为 /admin/categories 4.44∶1，均达到 3∶1。修复前的测量保留在 [结构化记录](UI验收.json) 的 issues 中。默认输入边框使用明暗主题令牌，成功态使用成功前景色。

[Edge 交互与测量](ui-recheck-browser.json)共 46 张截图，未发现页面横向溢出或未解析的描述引用。采用本地模拟接口，未扩展历史用户验收或 B5 范围。

[角色工作区证据](ui-recheck-role.json)


## 组件验收

补充回归仅覆盖原 /user/report 入口。历史占位页证据保留在 portalRegression.originalPlaceholder。现由 ReportView.vue 承接，直接复用 UserLayout.vue，嵌套 ThemeToggle（design.md §8.10），待收录 docs/pending-specs/UserLayout.md。顶栏 Icon、ElDropdown、ElDropdownItem、ElDropdownMenu，报修表单 ElForm、ElFormItem、ElInput、ElSelect、ElOption、ElRadioGroup、ElRadioButton、ElButton、ElAlert、ElDialog、ElTag、ElUpload 随 report 四档回归通过。分类业务范围不变。


分类页直接复用 DirectorySelect.vue（design.md §8.2，每页条数，内嵌 ElPopover）与 AdminDialogHeading（design.md §8.8，新增和编辑标题），与用户目录保持一致。原生表格替代 ElTable，无新增候选。分辨率见视觉截图/directory-*.png，模拟数据覆盖列表和图标编辑。用户管理共享目录样式后以模拟数据验证用户行渲染通过。

CategoryView 直接复用 ElFormItem、ElButton，嵌套 Icon 展示本地预设，替换数字排序以便直观选择。页面内实现，无新增候选组件。模拟接口编辑弹窗 1440、768、390 选择保存通过，未覆盖真实库及整页验收。 见视觉截图/icon-{1440,768,390}.png。

**使用与复用**　按[组件登记表](../../../../../../docs/ui-assets.md)核对项目组件、父路由与嵌套模板。本功能涉及 6 个项目组件、21 种库控件。

| 组件 | 直接使用位置 | 复用方式与原因 | 规范 |
|---|---|---|---|
| [AdminLayout](../../../../../../repair-web/src/views/admin/AdminLayout.vue) | `/admin/categories` | 直接复用。由 /admin 父路由统一提供侧栏、顶栏和账号操作，子页通过 RouterView 呈现。 | [待收录](../../../../../../docs/pending-specs/AdminLayout.md) |
| [UserAvatar](../../../../../../repair-web/src/components/UserAvatar.vue) | [AdminLayout.vue](../../../../../../repair-web/src/views/admin/AdminLayout.vue) | 直接复用。账号区与个人资料使用同一头像规则。 | [design.md §8.14](../../../../ui/design.md) |
| [AdminDialogHeading](../../../../../../repair-web/src/components/AdminDialogHeading.vue) | [AdminLayout.vue](../../../../../../repair-web/src/views/admin/AdminLayout.vue) | 直接复用。个人资料、退出以及 AdminHeader.vue 中的通知和帮助共用标题与说明。 | [design.md §8.8](../../../../ui/design.md) |
| AdminPage.vue | CategoryView.vue | 直接使用，抽离复用页面间距与标题，按钮由页面插槽提供，无内部组件库控件。四档回归见 evidence/ui/admin-page.md。 | 待收录 docs/pending-specs/AdminPage.md |
| AdminHeader.vue | AdminLayout.vue | 抽离复用。常驻顶栏，嵌套复用 ThemeToggle、AdminDialogHeading。用户与分类切换回归通过，见 evidence/ui/admin-header.md，本轮已复验导入页。 | 待收录 docs/pending-specs/AdminHeader.md |
| [ThemeToggle](../../../../../../repair-web/src/components/ThemeToggle.vue) | [AdminHeader.vue](../../../../../../repair-web/src/components/AdminHeader.vue) | 直接复用。由共享顶栏统一切换并记住明暗主题。 | [design.md §8.10](../../../../ui/design.md) |

**组件库使用**　按直接渲染的模板列出。同一控件在一个模板内使用多次只列一次。

| 使用模板 | Element Plus | @iconify/vue |
|---|---|---|
| [CategoryView.vue](../../../../../../repair-web/src/views/admin/CategoryView.vue) | ElButton、ElDialog、ElForm、ElFormItem、ElInput、ElPagination、ElRadio、ElRadioGroup、ElSkeleton、ElSkeletonItem、ElTag | Icon |
| [UnavailableWorkspaceView.vue](../../../../../../repair-web/src/views/UnavailableWorkspaceView.vue) | ElButton、ElEmpty | Icon |
| [AdminLayout.vue](../../../../../../repair-web/src/views/admin/AdminLayout.vue) | ElButton、ElDialog、ElDrawer、ElDropdown、ElDropdownItem、ElDropdownMenu、ElTooltip | Icon |
| [AdminDialogHeading.vue](../../../../../../repair-web/src/components/AdminDialogHeading.vue) | — | Icon |
| AdminHeader.vue | ElButton、ElDialog | Icon |
| [ThemeToggle.vue](../../../../../../repair-web/src/components/ThemeToggle.vue) | — | Icon |

**待收录**　AdminLayout、AdminHeader、AdminPage 的候选规范均保留在 docs/pending-specs/。本轮边界修复复用现有控件，无其他新增候选。

**回归结果**　分类列表和用户管理共用标题与导航。窄屏操作区换行，创建、冲突与确认弹窗可操作。角色入口三档共 18 项通过。 组件登记和静态引用检查通过。完整用例、测量和自动化输出见 [UI验收.json](UI验收.json) 的 pages、automation 和 reuse。

### 弹窗背景宽度定向复测

- 公共滚动锁修复后，重新核对 1440 / 768 / 390 px 分类列表与各弹窗状态；非管理角色页面不使用此规则，保留原证据。
- [本轮浏览器证据](modal-width-20261219-browser.json) · [自动化与缺陷复现结论](../../../../evidence/ui/modal-width-20261219.json)

### 组织与楼栋定向回归（2026-12-19）

- 用户档案增量未改变本功能的业务交互，已用现有三档浏览器回归重新确认。
- [本轮浏览器证据](profile-catalogs-20261219-browser.json)

- 批量导入弹窗按钮更新后，重新验证故障分类页面在三个屏宽下的布局、对话框及错误反馈。未改动分类功能。关联浏览器复测：`.BearWhite/sdlc-workflow/build/archive/category/证据/import-actions-category-20261219-browser.json`。

## 独立导入页改动影响复验

- 共享布局、组件登记和采集脚本同步后重跑本功能浏览器场景；见[本轮证据](import-history-redesign-final-20261219-browser.json)。

## 新建用户宽屏改动影响复验

- 共享后台页面重新验证；见[浏览器证据](create-user-wide-20261219-browser.json)。

## progress 共享入口复核
仅工单子路由、用户布局、回执和资产登记有增量。保留原验收范围和截图。已检查角色守卫单测、用户端四档页面、管理分类入口和用户管理布局回归。未重跑真实登录写操作。

## 提交报修校验间距复核
仅报修页错误提示改为随内容排版。Edge 模拟接口在 1440、768、390、320px 均通过，故障描述与分类提示距下方内容至少 8px。截图见 report/证据/视觉截图/validation-review/validation-*.png。原验收范围不变。

## 报修回执改动的共享页面复测

后台分类页面模拟回归已完成，见[浏览器证据](receipt-modal-regression-20261220-browser.json)。
