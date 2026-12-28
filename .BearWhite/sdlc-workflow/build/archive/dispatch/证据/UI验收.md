# 自动派单 · 正式双岗增量复查（待验收）

**现行状态：P1 共享通知改动后的历史技术复验 PASS。** 本文旧日期、用户原确认和验收结论均仅为历史记录；不代表用户已接受本轮版本。

- 已按确认的桌面双栏、手机独立派单与维修工任务卡落地；规则、数据库与 API 未改。旧版截图为历史记录，不代表当前界面。
- Edge 四档共 8 项，附加共享后台导航 9 项、维修工落地及键盘退出 6 项；Vitest 52 项。深色、折叠分数、手机返回焦点、列表变空的筛选位置均已复测。该段保留当时复测范围。

## 历史用户确认 · 2026-12-26（不代表本次正式增量）

用户在隔离演练后明确回复「页面验收通过，继续做第三步小模型分流测试」。该次 B3 确认对应历史演练险情页面，包括报修和原单升级入口、管理员审核与纠正、值班岗接管。下文所列旧轮次复测记录保留其历史范围。

## 组件验收

### V15 当前实际渲染关系

下列为当前路由与控件 AST 频项，原历史验收意见保留。

- UserAvatar 直接复用 design.md §8.14: repair-web/src/views/admin/AdminDispatchView.vue, repair-web/src/views/admin/AdminDispatchWorkersView.vue, repair-web/src/views/admin/AdminLayout.vue, repair-web/src/views/user/UserLayout.vue
- DirectorySelect 直接复用 design.md §8.2: repair-web/src/views/admin/AdminDispatchView.vue, repair-web/src/views/admin/AdminEmergencyDutyView.vue, repair-web/src/components/AdminDirectoryLayout.vue, repair-web/src/views/ProductionEmergencyView.vue
- AdminPage 直接复用 docs/pending-specs/AdminPage.md: repair-web/src/views/admin/AdminDispatchView.vue, repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/admin/AdminEmergencyDutyView.vue, repair-web/src/components/AdminDirectoryLayout.vue, repair-web/src/views/EmergencyView.vue, repair-web/src/views/ProductionEmergencyView.vue
- AdminEmptyState 抽离复用 docs/pending-specs/AdminEmptyState.md: repair-web/src/views/admin/AdminDispatchView.vue, repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/ProductionEmergencyView.vue, repair-web/src/components/NoticeList.vue
- AdminLayout 直接复用 docs/pending-specs/AdminLayout.md: /admin/dispatch, /admin/dispatch/workers, /worker/tasks, /admin/emergencies, /duty/emergencies, /admin/dispatch/duty
- BuildingTreeSelect 直接复用 docs/pending-specs/BuildingTreeSelect.md: repair-web/src/views/admin/AdminDispatchWorkersView.vue
- AdminDialogHeading 直接复用 design.md §8.8: repair-web/src/views/admin/AdminDispatchWorkersView.vue, repair-web/src/views/admin/AdminEmergencyDutyView.vue, repair-web/src/views/admin/AdminLayout.vue, repair-web/src/views/ProductionEmergencyView.vue, repair-web/src/components/AdminHeader.vue, repair-web/src/components/NotificationCenter.vue
- AdminDirectoryLayout 直接复用 docs/pending-specs/AdminDirectoryLayout.md: repair-web/src/views/admin/AdminDispatchWorkersView.vue
- OrderRow 直接复用 docs/pending-specs/OrderRow.md: repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/user/UserOrdersView.vue
- TicketInformation 抽离复用 docs/pending-specs/TicketInformation.md: repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/user/UserOrdersView.vue
- TicketTimeline 抽离复用 docs/pending-specs/TicketTimeline.md: repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/user/UserOrdersView.vue
- TicketRepairProgress 抽离复用 docs/pending-specs/TicketRepairProgress.md: repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/user/UserOrdersView.vue
- TicketChatEntry 抽离复用 docs/pending-specs/TicketChatEntry.md: repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/user/UserOrdersView.vue
- TicketChatPanel 抽离复用 docs/pending-specs/TicketChatPanel.md: repair-web/src/views/worker/WorkerTasksView.vue, repair-web/src/views/user/UserOrdersView.vue
- UserLayout 直接复用 docs/pending-specs/UserLayout.md: /user/orders/:id?, /user/report
- EmergencyView 直接复用 design.md §8.8: repair-web/src/views/EmergencyEntryView.vue
- ProductionEmergencyView 直接复用 design.md §8.8: repair-web/src/views/EmergencyEntryView.vue
- AdminHeader 直接复用 docs/pending-specs/AdminHeader.md: repair-web/src/views/admin/AdminLayout.vue
- MobileWorkspaceTabs 直接复用 docs/pending-specs/MobileWorkspaceTabs.md: repair-web/src/views/admin/AdminLayout.vue, repair-web/src/views/user/UserLayout.vue
- PrivateTicketImage 抽离复用 docs/pending-specs/PrivateTicketImage.md: repair-web/src/components/TicketInformation.vue, repair-web/src/components/TicketTimeline.vue, repair-web/src/components/TicketChatPanel.vue
- ThemeToggle 直接复用 design.md §8.10: repair-web/src/views/user/UserLayout.vue, repair-web/src/components/AdminHeader.vue
- NotificationCenter 直接复用 docs/pending-specs/NotificationCenter.md: repair-web/src/views/user/UserLayout.vue, repair-web/src/components/AdminHeader.vue
- NoticeList 抽离复用 docs/pending-specs/NoticeList.md: repair-web/src/components/NotificationCenter.vue

- AdminDispatchView.vue: Icon, ElButton, ElTag
- AdminDispatchWorkersView.vue: Icon, ElPopover, ElButton, ElCheckbox, ElDialog, ElTag
- WorkerTasksView.vue: Icon, ElButton, ElDialog, ElInput, ElRadio, ElRadioGroup, ElTag
- UserOrdersView.vue: Icon, ElButton, ElDialog, ElInput, ElSkeleton, ElTag, ElOption, ElSelect, ElDatePicker, ElConfigProvider
- ReportView.vue: Icon, ElAlert, ElButton, ElDialog, ElForm, ElFormItem, ElInput, ElRadioGroup, ElTag, ElOption, ElRadioButton, ElSelect, ElUpload
- AdminEmergencyDutyView.vue: Icon, ElButton, ElCheckbox, ElCheckboxGroup, ElDialog, ElInput
- DirectorySelect.vue: Icon, ElPopover
- AdminEmptyState.vue: Icon
- AdminLayout.vue: Icon, ElButton, ElDialog, ElDrawer, ElDropdown, ElDropdownItem, ElDropdownMenu, ElTooltip
- BuildingTreeSelect.vue: Icon, ElPopover
- AdminDialogHeading.vue: Icon
- AdminDirectoryLayout.vue: Icon, ElPagination
- OrderRow.vue: Icon, ElTag
- TicketRepairProgress.vue: Icon
- TicketChatEntry.vue: Icon
- TicketChatPanel.vue: Icon, ElButton, ElInput
- UserLayout.vue: Icon, ElDropdown, ElDropdownItem, ElDropdownMenu
- EmergencyView.vue: ElButton, ElDialog, ElInput, ElTag, ElOption, ElSelect
- ProductionEmergencyView.vue: Icon, ElButton, ElDialog, ElDropdown, ElDropdownItem, ElDropdownMenu, ElImage, ElImageViewer, ElInput
- AdminHeader.vue: Icon, ElButton, ElDialog
- MobileWorkspaceTabs.vue: Icon
- PrivateTicketImage.vue: ElDialog
- ThemeToggle.vue: Icon
- NotificationCenter.vue: Icon, ElButton, ElDialog
- NoticeList.vue: Icon, ElButton


当前真实230条AST引用核对，候选规范待收录；原用户验收不改，实际回归及旧报告见本次V14局部证据。

| 组件 | 实际使用 | 处理 | 规范 | 回归 |
| --- | --- | --- | --- | --- |
| UserAvatar | repair-web/src/views/admin/AdminDispatchView.vue；repair-web/src/views/admin/AdminDispatchWorkersView.vue；repair-web/src/views/admin/AdminLayout.vue | 直接复用：调度候选人、用户列表及最近派单记录真实复用统一头像；历史使用小尺寸。 | design.md §8.14 | 最新实际渲染及回归证据 |
| DirectorySelect | repair-web/src/views/admin/AdminDispatchView.vue；repair-web/src/views/admin/AdminEmergencyDutyView.vue；repair-web/src/components/AdminDirectoryLayout.vue；repair-web/src/views/ProductionEmergencyView.vue | 直接复用：保持已验收的交互和主题。 | design.md §8.2 | 最新实际渲染及回归证据 |
| AdminPage | repair-web/src/views/admin/AdminDispatchView.vue；repair-web/src/views/worker/WorkerTasksView.vue；repair-web/src/views/admin/AdminEmergencyDutyView.vue；repair-web/src/components/AdminDirectoryLayout.vue；repair-web/src/views/EmergencyView.vue；repair-web/src/views/ProductionEmergencyView.vue | 直接复用：保持已验收的交互和主题。 | docs/pending-specs/AdminPage.md | 最新实际渲染及回归证据 |
| AdminEmptyState | repair-web/src/views/admin/AdminDispatchView.vue；repair-web/src/views/worker/WorkerTasksView.vue；repair-web/src/views/ProductionEmergencyView.vue；repair-web/src/components/NoticeList.vue | 抽离复用：正式险情、调度空卡及统一通知列表复用同一空状态。 | docs/pending-specs/AdminEmptyState.md | 最新实际渲染及回归证据 |
| AdminLayout | /admin/dispatch；/admin/dispatch/workers；/worker/tasks；/admin/emergencies；/duty/emergencies；/admin/dispatch/duty | 直接复用：管理端与已授权维修工工作区共用实际AdminLayout父壳、侧栏、移动抽屉、主题、个人资料与退出，不复制外壳。 | docs/pending-specs/AdminLayout.md | 最新实际渲染及回归证据 |
| BuildingTreeSelect | repair-web/src/views/admin/AdminDispatchWorkersView.vue | 直接复用：保持已验收的交互和主题。 | docs/pending-specs/BuildingTreeSelect.md | 最新实际渲染及回归证据 |
| AdminDialogHeading | repair-web/src/views/admin/AdminDispatchWorkersView.vue；repair-web/src/views/admin/AdminEmergencyDutyView.vue；repair-web/src/views/admin/AdminLayout.vue；repair-web/src/views/ProductionEmergencyView.vue；repair-web/src/components/AdminHeader.vue；repair-web/src/components/NotificationCenter.vue | 直接复用：保持已验收的交互和主题。 | design.md §8.8 | 最新实际渲染及回归证据 |
| AdminDirectoryLayout | repair-web/src/views/admin/AdminDispatchWorkersView.vue | 直接复用：与用户管理共用标题、选中栏、表格外框和分页。 | docs/pending-specs/AdminDirectoryLayout.md | 最新实际渲染及回归证据 |
| OrderRow | repair-web/src/views/worker/WorkerTasksView.vue；repair-web/src/views/user/UserOrdersView.vue | 直接复用：实际报修/维修工作区复用工单行模板；维修任务的真实状态和长标题按角色上下文展示。 | docs/pending-specs/OrderRow.md | 最新实际渲染及回归证据 |
| TicketInformation | repair-web/src/views/worker/WorkerTasksView.vue；repair-web/src/views/user/UserOrdersView.vue | 抽离复用：真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 | docs/pending-specs/TicketInformation.md | 最新实际渲染及回归证据 |
| TicketTimeline | repair-web/src/views/worker/WorkerTasksView.vue；repair-web/src/views/user/UserOrdersView.vue | 抽离复用：真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 | docs/pending-specs/TicketTimeline.md | 最新实际渲染及回归证据 |
| TicketChatEntry | repair-web/src/views/worker/WorkerTasksView.vue；repair-web/src/views/user/UserOrdersView.vue | 抽离复用：真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 | docs/pending-specs/TicketChatEntry.md | 最新实际渲染及回归证据 |
| TicketChatPanel | repair-web/src/views/worker/WorkerTasksView.vue；repair-web/src/views/user/UserOrdersView.vue | 抽离复用：真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 | docs/pending-specs/TicketChatPanel.md | 最新实际渲染及回归证据 |
| UserLayout | /user/orders/:id?；/user/report | 直接复用：保持已验收的交互和主题。 | docs/pending-specs/UserLayout.md | 最新实际渲染及回归证据 |
| EmergencyView | repair-web/src/views/EmergencyEntryView.vue | 直接复用：保留独立演练视图，只在演练构建挂载。 | design.md §8.8 | 最新实际渲染及回归证据 |
| ProductionEmergencyView | repair-web/src/views/EmergencyEntryView.vue | 直接复用：管理端与值班岗复用正式险情处理页面。 | design.md §8.8 | 最新实际渲染及回归证据 |
| AdminHeader | repair-web/src/views/admin/AdminLayout.vue | 直接复用：实际共享同一顶栏和通知入口；按当前工作区上下文显示帮助/身份，不扩大角色权限。 | docs/pending-specs/AdminHeader.md | 最新实际渲染及回归证据 |
| PrivateTicketImage | repair-web/src/components/TicketInformation.vue；repair-web/src/components/TicketTimeline.vue；repair-web/src/components/TicketChatPanel.vue | 抽离复用：真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 | docs/pending-specs/PrivateTicketImage.md | 最新实际渲染及回归证据 |
| ThemeToggle | repair-web/src/views/user/UserLayout.vue；repair-web/src/components/AdminHeader.vue | 直接复用：保持已验收的交互和主题。 | design.md §8.10 | 最新实际渲染及回归证据 |
| NotificationCenter | repair-web/src/views/user/UserLayout.vue；repair-web/src/components/AdminHeader.vue | 直接复用：从真实AdminHeader或UserLayout承载唯一通知模态，worker context不访问管理导入，保留代际标读和旧能力兼容。 | docs/pending-specs/NotificationCenter.md | 最新实际渲染及回归证据 |
| NoticeList | repair-web/src/components/NotificationCenter.vue | 抽离复用：三端 NotificationCenter 统一承载紧凑通知列表，保留同一阅读与角色跳转语义。 | docs/pending-specs/NoticeList.md | 最新实际渲染及回归证据 |
| TicketRepairProgress | repair-web/src/views/worker/WorkerTasksView.vue；repair-web/src/views/user/UserOrdersView.vue | 抽离复用：通过实际状态展示点线进度。 | docs/pending-specs/TicketRepairProgress.md | 隔离浏览器同状态回归见本轮专项 |

### 直接使用的库控件

- TicketRepairProgress.vue：Icon。

- AdminDispatchView.vue：Icon、ElButton、ElTag。
- AdminDispatchWorkersView.vue：Icon、ElPopover、ElButton、ElCheckbox、ElDialog、ElTag。
- WorkerTasksView.vue：Icon、ElButton、ElDialog、ElInput、ElRadio、ElRadioGroup、ElTag。
- UserOrdersView.vue：Icon、ElButton、ElDialog、ElInput、ElSkeleton、ElTag、ElOption、ElSelect、ElDatePicker、ElConfigProvider。
- ReportView.vue：Icon、ElAlert、ElButton、ElDialog、ElForm、ElFormItem、ElInput、ElRadioGroup、ElTag、ElOption、ElRadioButton、ElSelect、ElUpload。
- AdminEmergencyDutyView.vue：Icon、ElButton、ElCheckbox、ElCheckboxGroup、ElDialog、ElInput。
- DirectorySelect.vue：Icon、ElPopover。
- AdminEmptyState.vue：Icon。
- AdminLayout.vue：Icon、ElButton、ElDialog、ElDrawer、ElDropdown、ElDropdownItem、ElDropdownMenu、ElTooltip。
- BuildingTreeSelect.vue：Icon、ElPopover。
- AdminDialogHeading.vue：Icon。
- AdminDirectoryLayout.vue：Icon、ElPagination。
- OrderRow.vue：Icon、ElTag。
- TicketChatEntry.vue：Icon。
- TicketChatPanel.vue：Icon、ElButton、ElInput。
- UserLayout.vue：Icon、ElDropdown、ElDropdownItem、ElDropdownMenu。
- EmergencyView.vue：ElButton、ElDialog、ElInput、ElTag、ElOption、ElSelect。
- ProductionEmergencyView.vue：Icon、ElButton、ElDialog、ElDropdown、ElDropdownItem、ElDropdownMenu、ElImage、ElImageViewer、ElInput。
- AdminHeader.vue：Icon、ElButton、ElDialog。
- PrivateTicketImage.vue：ElDialog。
- ThemeToggle.vue：Icon。
- NotificationCenter.vue：Icon、ElButton、ElDialog。
- NoticeList.vue：Icon、ElButton。

### V17 工单增量共享复用回归（技术复拍）

- 复拍原状态/视口 115 张；实际全量 Playwright、前端门及静态复用证据见 [复拍索引](V17-B3-历史专项复拍/复拍索引.json)。历史用户确认保留，不冒充新签收。
- 待收录/回归：原页面真实共享组件与候选规范逐项核对，新增操作组件按能力控制，不新增伪入口。
- `UserAvatar`：直接复用；规范 `design.md §8.14`。
- `DirectorySelect`：直接复用；规范 `design.md §8.2`。
- `AdminPage`：直接复用；规范 `docs/pending-specs/AdminPage.md`。
- `AdminEmptyState`：抽离复用；规范 `docs/pending-specs/AdminEmptyState.md`。
- `AdminLayout`：直接复用；规范 `docs/pending-specs/AdminLayout.md`。
- `DispatchTaskOperations`：新增组件；规范 `docs/pending-specs/DispatchTaskOperations.md`。
- `BuildingTreeSelect`：直接复用；规范 `docs/pending-specs/BuildingTreeSelect.md`。
- `AdminDialogHeading`：直接复用；规范 `design.md §8.8`。
- `AdminDirectoryLayout`：直接复用；规范 `docs/pending-specs/AdminDirectoryLayout.md`。
- `OrderRow`：直接复用；规范 `docs/pending-specs/OrderRow.md`。
- `TicketInformation`：抽离复用；规范 `docs/pending-specs/TicketInformation.md`。
- `TicketTimeline`：抽离复用；规范 `docs/pending-specs/TicketTimeline.md`。
- `TicketRepairProgress`：抽离复用；规范 `docs/pending-specs/TicketRepairProgress.md`。
- `TicketChatEntry`：抽离复用；规范 `docs/pending-specs/TicketChatEntry.md`。
- `TicketChatPanel`：抽离复用；规范 `docs/pending-specs/TicketChatPanel.md`。
- `WorkerTaskOperations`：新增组件；规范 `docs/pending-specs/WorkerTaskOperations.md`。
- `UserLayout`：直接复用；规范 `docs/pending-specs/UserLayout.md`。
- `EmergencyView`：直接复用；规范 `design.md §8.8`。
- `ProductionEmergencyView`：直接复用；规范 `design.md §8.8`。
- `AdminHeader`：直接复用；规范 `docs/pending-specs/AdminHeader.md`。
- `MobileWorkspaceTabs`：直接复用；规范 `docs/pending-specs/MobileWorkspaceTabs.md`。
- `PrivateTicketImage`：抽离复用；规范 `docs/pending-specs/PrivateTicketImage.md`。
- `ThemeToggle`：直接复用；规范 `design.md §8.10`。
- `NotificationCenter`：直接复用；规范 `docs/pending-specs/NotificationCenter.md`。
- `NoticeList`：抽离复用；规范 `docs/pending-specs/NoticeList.md`。
- `AdminDispatchView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElTag。
- `AdminDispatchWorkersView.vue`：@iconify/vue:Icon, element-plus:ElPopover, element-plus:ElButton, element-plus:ElCheckbox, element-plus:ElDialog, element-plus:ElTag。
- `WorkerTasksView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput, element-plus:ElRadio, element-plus:ElRadioGroup, element-plus:ElTag。
- `UserOrdersView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput, element-plus:ElSkeleton, element-plus:ElTag, element-plus:ElOption, element-plus:ElSelect, element-plus:ElDatePicker, element-plus:ElConfigProvider。
- `ReportView.vue`：@iconify/vue:Icon, element-plus:ElAlert, element-plus:ElButton, element-plus:ElDialog, element-plus:ElForm, element-plus:ElFormItem, element-plus:ElInput, element-plus:ElRadioGroup, element-plus:ElTag, element-plus:ElOption, element-plus:ElRadioButton, element-plus:ElSelect, element-plus:ElUpload。
- `AdminEmergencyDutyView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElCheckbox, element-plus:ElCheckboxGroup, element-plus:ElDialog, element-plus:ElInput。
- `DirectorySelect.vue`：@iconify/vue:Icon, element-plus:ElPopover。
- `AdminEmptyState.vue`：@iconify/vue:Icon。
- `AdminLayout.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElDrawer, element-plus:ElDropdown, element-plus:ElDropdownItem, element-plus:ElDropdownMenu, element-plus:ElTooltip。
- `DispatchTaskOperations.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput。
- `BuildingTreeSelect.vue`：@iconify/vue:Icon, element-plus:ElPopover。
- `AdminDialogHeading.vue`：@iconify/vue:Icon。
- `AdminDirectoryLayout.vue`：@iconify/vue:Icon, element-plus:ElPagination。
- `OrderRow.vue`：@iconify/vue:Icon, element-plus:ElTag。
- `TicketRepairProgress.vue`：@iconify/vue:Icon。
- `TicketChatEntry.vue`：@iconify/vue:Icon。
- `TicketChatPanel.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElInput。
- `WorkerTaskOperations.vue`：element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput。
- `UserLayout.vue`：@iconify/vue:Icon, element-plus:ElDropdown, element-plus:ElDropdownItem, element-plus:ElDropdownMenu。
- `EmergencyView.vue`：element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput, element-plus:ElTag, element-plus:ElOption, element-plus:ElSelect。
- `ProductionEmergencyView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElDropdown, element-plus:ElDropdownItem, element-plus:ElDropdownMenu, element-plus:ElImage, element-plus:ElImageViewer, element-plus:ElInput。
- `AdminHeader.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog。
- `MobileWorkspaceTabs.vue`：@iconify/vue:Icon。
- `PrivateTicketImage.vue`：element-plus:ElDialog。
- `ThemeToggle.vue`：@iconify/vue:Icon。
- `NotificationCenter.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog。
- `NoticeList.vue`：@iconify/vue:Icon, element-plus:ElButton。


## 组件样式统一

调度工具栏按钮、分段控件、工单状态和候选人头像对照既有页面统一。详见 [实施记录](../界面统一-实施记录.md) 与 [组件统一复测](组件统一复测.json)。当前截图在「视觉截图/组件统一」，等用户确认，不替换既有视觉验收结论。

## 管理端滑块对照

调度直接复用用户管理分段样式，类别页继续沿用同一外观。桌面选中块 31px、轨道 37px；小屏与用户管理同为 44px 触控高度。对照：[实测记录](滑块统一复测.json) · [实测截图](视觉截图/滑块统一/admin-segments-comparison.png)。视觉验收仍待用户确认。

## 维修工配置表格

实施确认见 [维修工配置改版](../维修工配置改版草稿/实施确认.md)。沿用 UserAdminView 的 shared directory.css 表格、状态点和行内操作样式，复用 UserAvatar；窄屏把状态和上限移至姓名下方。名单与编辑弹窗的实测截图见 [本轮复测](维修工配置复测.json)。实际界面仍待用户确认。

## 维修技能选择

复用 ElSelect / ElOption，多选列表独立滚动，收起保留前两项与数量；启用故障分类是选项来源。见 [实际截图与复测](技能多选复测.json)。视觉验收仍待用户确认。

技能入口改为只读按钮，搜索输入仅出现在打开的弹层内。见 [面板搜索复测](技能面板搜索复测.json)。

技能浮层按弹窗可见边界计算上／下可用空间。弹窗外层不出现滚动条，技能列表独立滚动。见 [边界复测](技能下拉边界复测.json)。

维修工名单复用用户管理的勾选、每页条数与数字上下页。勾选只在本页生效，无批量写入。实际截图见 [名单及分页复测](名单分页复测.json)。

维修工批量编辑采用显式全量覆盖，先核对名单和清空项，再独立写入并回报逐人结果。见 [批量覆盖复测](批量覆盖复测.json)。

### 维修工配置：复用用户管理目录布局

正式实现接入 AdminDirectoryLayout；不再单独维护名单标题、选中操作栏、表格外框或分页。单人编辑和批量全量覆盖规则不变。Edge 10 项通过，截图覆盖 1440、768、390、320，详见 [共用布局复测](共用目录布局复测.json)。视觉结果仍待用户确认。

### 批量栏原位切换

保留直接勾选；选中后说明原位换成批量栏。四档宽度下单选、全选及取消均未观察到表头位移。用户管理保持原行为。见 [本机实测](批量栏原位切换复测.json)；视觉仍待确认。

### 2026-12-20 补派设计复核

仅更新功能设计来源摘要。核对原设计摘要及 §3.1，页面合同、组件和前端源码未变。列表数据改按提交时间排列，本轮未重跑浏览器，沿用原视觉范围和待确认结论。

### 险情后端模拟范围核对

移除新增第二步设计段后，原功能设计摘要与上次记录一致。同步文档引用摘要，未改页面、组件、视觉结论或验收范围。未开展险情前端验收。

repair-ai 迁移仅更新功能设计中的服务接口与评测说明。§3.1、前端组件和视觉行为继续沿用已验收版本。本次刷新功能设计文件的证据散列，原用户验收范围与截图保持有效。


## 2026-12-26 Python 非 UI 变更回归

仅续验 .BearWhite/sdlc-workflow/build/archive/dispatch/功能设计.md 的非 UI 指纹。当前前端样式、单测、构建、Token 和复用检查通过；mock 浏览器 58 张新截图，代表截图同源对照见 .BearWhite/sdlc-workflow/build/archive/dispatch/证据/Python工程质量/ui-recheck.json。原用户确认、历史页面及组件验收结论保留，无新的用户视觉确认，本次未改 UI 源码或访问真实后台。

## 实际维修完成联动（待用户确认）

工作台复用现有任务卡和 Element Plus ElDialog/ElRadioGroup/ElRadio，普通任务不加险情选项，仅确认正式 ALERT 的两选无默认。1440/320两档四图已实际采集并经独立视觉复核；原单待确认继续显示未解除并允许原案补报。详见 [专项证据](维修完成险情联动验证.json)。旧页面指纹保留，当前仍FAIL待用户确认和历史范围重新采集。


## 险情交互增量 · 组件验收

ProductionEmergencyView 直接复用 AdminPage、DirectorySelect、DispatchNotices 和 ElButton、ElTag，保留筛选与状态操作。

AdminHeader 嵌套于管理布局，和 DispatchNotices 均沿用 RouterLink、ElButton，区分已读和直达操作。

WorkerTasksView 直接复用 ElTag 标识已接管，移动接管通过。

沿用 design.md §8.1、§8.2、§8.3、§8.5，时间线为本页有序列表，无新增候选。

ProductionEmergencyControllerTest 16/16，Checkstyle 0，正式模拟浏览器 10/10，vue-tsc 通过。全仓严格检查仍有 6 项 GAP，历史 category 工作台控件清单不一致，待复验。

截图见 视觉截图/险情交互复核/，用户验收待确认。


## 核查工作台 · 组件验收

ProductionEmergencyView.vue 直接复用 AdminPage、AdminDialogHeading 与交接用 DirectorySelect，值班端沿用 DispatchNotices，管理端经布局嵌套 AdminHeader，避免重复铃铛。

沿用 design.md §8.1、§8.2、§8.5、§8.8、§8.11。Icon 表达责任分组，ElButton、ElDialog、ElInput 完成选填核查，ElDropdown、ElDropdownMenu、ElDropdownItem 收纳低频操作，ElImage 与 ElImageViewer 复用授权预览。进度条及记录为页面内语义列表，无新增候选。

正式核查、通知深链、值班安排、本人接管、报修登记和维修完成回归通过。全仓重验仍受 archive/category 对 WorkerTasksView.vue 控件清单不一致阻断。

四张实测对照通过本轮专项复核。待核查双栏顶部约 191 px，原型约 194 px，照片上沿约 563 px，原型约 572 px。维修进度、原文折叠和最近三条记录可见。弹窗宽 628 px，选填取代原稿必填，遮罩下保持页面栏宽。全局导航、字形、提示文案及照片存在差异。

[原型与浏览器实测叠加对照](核查工作台对照.html) · [桌面与移动截图](视觉截图/核查工作台)

正式险情 Playwright 12/12，桌面 1672×941、移动 390×844，前端单测 52/52，lint、Stylelint、格式及生产构建通过（存在大于 500 kB 的分块警告）。离线 Java 140 通过、56 跳过，Checkstyle 0，最终正式险情及架构 26/26。浏览器使用模拟接口及合成附件，后端独立使用隔离测试库。

全仓严格检查仍有 6 项历史证据缺口，未扩大此前用户确认范围。


### 核查字号复验与组件验收

核查页字号以调度安排为准。AdminPage 保留统一页标题，分组和详情标题 18px，AI 摘要正文 16px，报修原文 14px，辅助信息 13px。按钮和弹窗沿用公共字号。

ProductionEmergencyView.vue 直接复用 AdminPage、AdminDialogHeading、ElButton、ElInput、ElDialog，嵌套布局与照片预览不变，沿用 design.md §8.1、§8.2、§8.8，无新增候选。Playwright 模拟回归 12/12，含核查、调度值班、接管和报修。全仓历史 category 控件清单仍待复验。

截图见 dispatch 证据/视觉截图/核查字号复验/。

### 险情空分组 · 组件验收

ProductionEmergencyView.vue 直接复用 @iconify/vue Icon 的 clipboard-text 和 tray，按 design.md §8.15 居中显示空分组标题。嵌套组件及 Element Plus 控件未变，无新增候选。模拟浏览器桌面、手机和通知深链 3/3 通过。 见证据目录下 视觉截图/核查空状态/。

### 浮动消息 · 组件验收

ProductionEmergencyView、EmergencyView、AdminDispatchView、AdminDispatchWorkersView、AdminEmergencyDutyView 直接复用 ElMessage.success（design.md §8.9），避免挤动页面。编程式服务不改变静态或嵌套控件，无新增候选。正式险情及调度模拟浏览器 22/22 通过，独立演练环境未运行。 见证据目录下 视觉截图/浮动消息/empty-review-390.png。

## 处理记录时间轴专项（待用户确认）
原列表与控件复用，跨天、同日、昨日和跨年时间同列、圆点/标题/备注偏差及展开位移0px，1672/390/320截图与测量见 [专项复测](险情处理记录时间轴复测.json)。局部截图不替代既有历史全页证据与用户验收。

## 调度双卡共享空状态（待用户确认）

实际抽离 AdminEmptyState 并由 AdminDispatchView、ProductionEmergencyView 共用。三档空态及六项既有工作流回归9/9，桌面空卡同高、图标文字水平居中，保留原移动单列。见 [专项复测](调度共享空状态复测.json)，不刷新历史全页验收。

## 最近派单记录紧凑布局（待用户视觉验收）

复用已有目录表格 CSS、UserAvatar、ElTag 与 AdminEmptyState，不新增独立组件及库关系。10/10 实际浏览器测试，1440/390/320 折叠及展开六张截图见 [专项复测](派单记录紧凑布局复测.json)。

## 派单匹配依据原型纠正（2026-12-27）
展开区域已按用户原型调整：整行极浅底、左13/18px标题分数、右8px圆角矩形标签。1440/390/320真实浏览器专项及原回归10/10，截图与实测见 [派单匹配依据原型复测](派单匹配依据原型复测.json)。本轮不替代用户确认和独立视觉验收，不刷新旧全页 PASS/指纹。

### 匹配依据桌面标签二次复验
按独立评审调整桌面尺寸和排列，实际11/11通过，4档截图与几何详见最新机器证据；不代表独立复验已经批准。

## 派单通知紧凑浮层（2026-12-27）
新原型已实施、三档真实mock及原回归12/12，开/读/滚动/空态截图及几何见 [派单通知紧凑浮层复测](派单通知紧凑浮层复测.json)。本轮仅局部增量，不替代独立与用户确认、旧全页验收不刷新。

### 派单通知窄屏实际内容视口纠正
按首轮独立意见修复右边框裁切；390/320面板351/281、左右12px，1440保持，真实浏览器12/12。本轮新证据见主摘要，首轮历史 unapproved 证据保留。

## 管理员统一通知模态（2026-12-27）
唯一顶部入口、原模态壳、真实 NoticeList 共用、绿色确认已读、重复ID去重及导入/离线说明。三档与旧回归14/14，截图和测量 [管理员统一通知模态复测](管理员统一通知模态复测.json)，独立与用户验收待完成，旧全页证据不刷新。

## 全来源通知合并精简（2026-12-27）
标读焦点、指定冗余文字、独立导入空区按用户确认优化。最新14/14、21张截图/3份几何见 [全部通知合并精简复测](全部通知合并精简复测.json)，真实日期与旧API缺失时间兜底均验证，独立及用户验收待完成；旧全页证据保留。

### 底部快捷链接删除（2026-12-27）
末尾空白footer已删，只保留真实导入行查看链接；最新14/14、三档实拍见主证据v2，独立和用户验收待完成。

### 通知查看链接亮暗反馈（2026-12-27）
仅通知列表查看操作无下划线，亮暗主题淡底和键盘焦点可见，移动保持同排；最终14/14、33张实拍及三档几何见主证据v3，历史不刷新。

## 组件验收补充（值班周表）

值班安排直接复用 AdminPage（docs/pending-specs/AdminPage.md），周表按 design.md §8.4 使用原生表格以跨行表达时段，取消目录分页与筛选。编辑直接复用 AdminDialogHeading、DirectorySelect，嵌套 ElPopover。沿用 ElButton、ElInput、ElCheckboxGroup、ElCheckbox、ElDialog、ElMessage 和 Iconify（§8.1、8.2、8.8、8.9）。无新增候选。Edge 模拟 1440、768、390、320 四档通过，覆盖跨周、合并分页、停用入口、冲突重试、完整双班。未复验其他页面，历史 FAIL 保留。 见 [桌面周表](视觉截图/周表/week-1440.png) 和 [移动周表](视觉截图/周表/week-320.png)。

## 组件验收补充（时间方框与班次卡片）

值班周表直接复用 AdminPage（docs/pending-specs/AdminPage.md）。原生表格与班次按钮按 design.md §8.3、§8.4 呈现时间方框与卡片，只保留列间竖线。沿用编辑弹窗与原有嵌套控件，详见周表组件验收，无新增候选。Edge 模拟 1440、768、390、320 四档 4/4 通过，复核桌面和手机截图。 [桌面](视觉截图/周表卡片/week-1440.png) · [手机](视觉截图/周表卡片/week-320.png)

## 组件验收补充（连续时间列）

周表左侧直接使用原生行标题跨行连接时间格（design.md §8.4），直角共边，零内边距。右侧卡片、嵌套编辑控件及组件库沿用周表卡片验收范围，无新增候选。Edge 四档模拟回归 4/4 通过。 [桌面截图](视觉截图/连续时间列/week-1440.png)

## 组件验收补充（等高时间列）

值班周表继续直接使用原生表格与按钮（design.md §8.3、§8.4），卡片纵向填满时段，时间列首尾等高。嵌套编辑控件和组件库沿用周表卡片范围，无新增候选。Edge 模拟四档 4/4 通过，13 格高度差与 21 张卡片边界误差均 ≤1px。 [桌面截图](视觉截图/等高时间列/week-1440.png)

## 组件验收补充（排班卡片悬浮）

排班页直接复用 design.md §8.3、§8.4 卡片与表格规范，原生按钮保留完整时段点击区，内层卡片增加底色、细边和悬浮反馈。嵌套控件及组件库沿用周表卡片范围，无新增候选。Edge 模拟四档 4/4 通过，1440 下验证卡片间距 8px、鼠标悬停与 Tab 聚焦上浮 4px。 [悬浮截图](视觉截图/卡片悬浮/week-hover-1440.png)

## 组件验收补充（白底卡片）

值班周表直接沿用 design.md §8.3、§8.4，卡片改用 surface 区分表头，保留边线和上浮。组件库及嵌套复用同卡片悬浮记录，无新增候选。Edge 四档模拟回归 4/4 通过。 [截图](视觉截图/白底卡片/week-1440.png)

## 组件验收补充（统一页头）

值班安排、险情处理直接复用 AdminPage（docs/pending-specs/AdminPage.md），父路由共用 AdminLayout，移除页面间距及侧栏例外。标题操作复用 ElButton 和 Iconify，依 design.md §8.1、§8.7、§9.1，嵌套业务控件不变，无新增候选。Edge 模拟回归 6/6，宽屏标题、操作区和正文边缘对齐，移动端沿用 16px 间距。 [值班安排](视觉截图/统一页头/week-1440.png) · [险情处理](视觉截图/统一页头/empty-review-1672.png)

## 组件验收补充（标题计数）

调度安排及险情处理直接复用 AdminPage（docs/pending-specs/AdminPage.md）。目录页经 AdminDirectoryLayout 嵌套复用，保留 badge 插槽，统一灰色胶囊样式。无新增组件库控件或候选。Edge 调度四档、正式险情两档模拟回归 6/6，含数量断言与用户目录回归，独立演练页未运行。 [调度](视觉截图/标题计数/history-1440.png) · [险情](视觉截图/标题计数/workbench-pending-1672.png)

## 2026-12-27 P0 全页技术复验（非用户 ACCEPTED）

使用本机前端入口，以 Edge 实际渲染、合成 API 复验调度安排、维修工配置、维修工任务、我的工单、管理险情、值班险情、报修与值班安排。八路由均重新拍摄 1440／768／390 的默认态，共 24 张；其余现有状态一并核对，额外留下 320px 记录。值班默认态从无事件参数的实际路由进入，领取后深链接状态独立记录。报修限流验证提示未提交并保留草稿，恶化补报验证关联到原工单。角色拒绝为工作区路由保护，不误记成任务接口 403。

320px 窄屏：系统管理标题与主题切换图标净距实测 12px；通知标题的 30 位合成险情编号在亮暗主题完整断行，标题绘制/滚动宽度均为 135px。引入标题和编号的浏览器计算断言，未改变其他布局或业务 API。保留统一通知弹窗、原地标读、焦点回归及会话权限既有行为。

## 组件验收（本轮）

沿用 AdminHeader、AdminLayout 和 ThemeToggle 的已有触控区与主题 Token，管理端和维修工共用 NoticeList；空列表继续使用 AdminEmptyState。用户侧保持 UserLayout、OrderRow 与原表单和对话框。未新增项目或库控件，组件登记和直接渲染关系复验通过（208 条渲染关系、6 份组件记录），以该页既有控件清单为准。

四组 Playwright 46/46，通过的默认态独立复拍 8/8、1/1 和 320px 窄屏初验 6/6 是重复覆盖，不累加成新的用例总数。Vitest 52/52，ESLint、格式、Stylelint、Token 和复用核对通过。未操作业务库和现有服务，未进行真实通知或模型测试。历史 UI 确认不扩写到本轮；本轮是技术 PASS，用户视觉接受与 B5 仍未记录。

[全页矩阵与源指纹](P0全页门禁复验/matrix.json) · [浏览器结果](P0全页门禁复验/playwright-results.json) · [样式与单测](P0全页门禁复验/automation.json) · [320px 管理端截图](P0窄屏修复复验/空态/empty-dispatch-320.png) · [亮色长编号](P0窄屏修复复验/通知/notice-full-case-number-light-320.png) · [暗色长编号](P0窄屏修复复验/通知/notice-full-case-number-dark-320.png)


## 2026-12-27 B5 用户确认

用户于 18:35:27（UTC+08）明确选择“确认现有功能，归档并进入 P1”。[复查原话及范围](用户复查-20261227.md)。现有派单、险情和值班界面与业务范围 ACCEPTED；技术通过证据及历史审阅记录原样保留。该确认不包括真实外部模型/站外通知、新功能、未测用例或未确定的生产阈值。


## P1 通知共享入口历史技术回归

现技术 PASS，源指纹与新实拍已重核；历史确认范围保留在 [逐字节变更前报告](P1通知接入前-UI验收.json)、[原文](P1通知接入前-UI验收.md)。本次不是用户对 P1 的新接受。详见 [技术核对](P1历史技术复验.json)。


## P1 V12 删除已读增量：历史页面兼容复验

旧版技术验收原文件已逐字保留为 [V12前JSON](P1-V12前-UI验收.json) 与 [原文](P1-V12前-UI验收.md)。现行技术 PASS 仅覆盖隔离V11无删除能力、V10原模态和关联历史回归。受影响视觉状态同夹具重拍，其余经源边界与实测验证复用原图，原用户确认不扩大、不代签。详见 [完整影响和复验核对](P1-V12历史兼容复验.json)。


## P1 V12 查看成功后标读微增量：历史页面兼容复验

旧版技术验收原文件已逐字保留为 [查看标读前JSON](P1-V12查看标读前-UI验收.json) 与 [原文](P1-V12查看标读前-UI验收.md)。现行技术 PASS 覆盖隔离新能力精确授权查看后标读、失败不标，V11/旧V12及V10无能力手动兼容与原模态和历史回归。原查看不标读是历史语义，不再用于判定新能力。受影响视觉状态同夹具重拍，其余经源边界与实测验证复用原图，原用户确认不扩大、不代签。详见 [完整影响和复验核对](P1-V12查看标读历史复验.json)。


## P1 维修工统一控制台历史复验

旧技术报告逐字保留：[原JSON](P1-worker-shell前-UI验收.json)、[原文](P1-worker-shell前-UI验收.md)。现行六模块独立真实隔离浏览器、共享角色菜单和新旧通知行为技术PASS，受影响状态真实重拍，历史用户确认不扩大。详见[复验核对](P1-worker-shell历史技术复验.json)。


## 维修工详情标题焦点定向复验

用户20:58:25确认仅非交互标题程序聚焦的蓝框去除；焦点机制与可操作控件键盘反馈不变。旧[结构化报告](详情焦点修正前-UI验收.json)、[正文](详情焦点修正前-UI验收.md)逐字保存；现仅更新WorkerTasksView源指纹，1440/390隔离实测2/2、4图证明标题activeElement且无outline，真实Tab至按钮仍有2px实线焦点，未调用标读。原状态截图不重标；新增两项焦点状态，详见[局部复验](详情焦点局部复验.json)。不扩大用户验收范围。


## 维修工任务页移除重复值班横幅定向复验

用户21:05（UTC+08）确认移除“我的任务”顶部重复险情值班横幅；仅此局部区域变化，合资格左侧值班入口、原值班/工单内关联险情、通知焦点与完成维修语义保留。旧[结构化报告](值班横幅移除前-UI验收.json)、[正文](值班横幅移除前-UI验收.md)逐字保存；现更新该组件源哈希，重新引用真实隔离四宽当前任务页/通知及1440/390焦点截图；新增无横幅实拍与关联险情证据。13/13通过，32图，首轮夹具差异与最新证据均保留。普通无值班资格的拒绝和旧完成维修状态未渲染该横幅，仍为历史证据。详见[局部复验](值班横幅移除局部复验.json)。不扩大历史用户接受或替代当前用户B5。


## P2 工单内沟通旧 V12 兼容复验

旧版[结构化报告](P2工单沟通前-UI验收.json)、[原文](P2工单沟通前-UI验收.md)逐字保存；新实际共享组件结构、旧V12聊天能力缺失且伪造深链不显示/调用聊天，原通知与险情业务不变。实际浏览器、组件AST、截图与指纹复核见[兼容复验](P2工单沟通历史兼容复验.json)，既有用户验收范围保留，不替代P2个人验收。

## V14 局部技术复验

当前真实组件关系230。原本人确认与旧全部证据保留。实际被影响状态的定向18/18中对应场景通过；本报告实际同名替换截图29项。 证据：.BearWhite/sdlc-workflow/build/archive/notification/证据/V14维修完成证据与任务栏/前端对照结论.md；原报告快照：.BearWhite/sdlc-workflow/build/archive/notification/证据/V14维修完成证据与任务栏/历史原报告/dispatch。

## 任务分组与双端进度历史技术复验

本轮对本报告的 38 个受影响截图引用按既有路线、状态和视口重新采集。 原用户确认范围保留。见[隔离浏览器专项](../../../notification/证据/任务分组与双端进度/历史受影响浏览器专项.json)及[同状态实拍清单](../../../notification/证据/任务分组与双端进度/历史重拍清单.json)。

### V15 个人中心公共布局定向复验（2026-12-28）

- 使用实际 Chromium 浏览器驱动当前 Vite 静态页面，业务请求由测试夹具接管，禁止转发 API/WebSocket；未启动独立完整应用，也未访问真实业务数据。
- 同路由、同状态、同宽度重拍 98 个截图引用；其余 17 个既有引用按原版本保留，未将旧图声明为本轮实拍。原用户确认及验收意见不变。
- 当前源文件变化、截图哈希和本轮浏览器实测结果见 [V15 历史复验证据](V15历史同状态复验.json)。这是技术回归，不是用户验收签字。

## V16 紧急照片定向复验

在禁止访问真实 API / WebSocket 的静态夹具中重拍 64 个同路由、同状态、同宽度的相关证据。其余 51 个截图引用保留原版本，不声明为本次重拍；既有用户验收未修改。

技术证据：[复验范围.json](../../../notification/证据/V16紧急现场照片-前端复验/复验范围.json)。


## 工单与险情前端技术复验（2026-12-28）

串行 Edge 回归覆盖管理员险情核查、值班险情处理和报修人工单详情。自动确认展示使用服务端截止时间，原版本仍标记暂停时保留对应提示；超时后进入历史仍可查看和补报未解除险情。险情详情中现场照片按轮次显示。

本轮同状态重拍并更新 40 个截图引用。专项目录另附九张场景图，原截图及原用户验收保留。

### 组件验收补充

工单详情直接复用 TicketInformation、TicketRepairProgress 与 TicketTimeline，附件仍经原嵌套 PrivateTicketImage 处理。工单动作和图片预览沿用 Element Plus ElButton、ElDialog（design.md §8.1、§8.8）；险情工作台沿用已登记的控件与图标。组件继续使用 docs/pending-specs 中现有候选规范，本轮无新增候选。

复用检查和相关页面回归结果见[视觉对照](../../progress/证据/工单与险情前端技术复验/视觉对照.md)及[运行结果](../../progress/证据/工单与险情前端技术复验/运行结果.json)。

### PR #12 测试维护

Playwright 全套 CI 时间预算调整为 20 分钟，单用例仍为 30 秒，保持单 worker。仅调整测试，页面与本人验收范围不变。执行结果见 [PR 检查](https://github.com/BearWhite666/repair-system/pull/12/checks)。
