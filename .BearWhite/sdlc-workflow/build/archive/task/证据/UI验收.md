# task UI 验收（B3 技术核验）

本轮真实组件通过独立合成浏览器和完整隔离端到端回归，历史 UI 的498条旧图路径已逐状态/尺寸重拍。B3技术 PASS 不替代用户18:03手测原话或 B5 完整核对。

## 基准与确认

- [开发与用户确认](../B2实施记录.md)；[功能设计](../功能设计.md)。工单目录按第二版、调度布局按已确认布局复用现有样式。
- 1440、768、390 标准视口；320 补充实际图。重点权限、空态、抽屉/弹窗、键盘焦点、无伪入口。

## 自动化验证

- B3 [任务专项](B3-task专项浏览器核验.json) 24/24，仪表化默认态8/8；原24源与新增8源各自记录。
- B4 [完整E2E](B4-完整Playwright核验.json)：首轮292/293，唯一旧占位断言单独复测1/1（不是同一轮293/293）。
- [样式单元构建](B4-前端门禁核验.json)、[根静态](B4-根静态门禁.json)。

## 页面与状态

- `/admin/tickets/:id([0-9]+)?`：default, detail, exceptions, empty, error, dark, detail-dark, page-filter-focus, expired-target。
- `/admin/dispatch`：default, approval, reject-empty, reject-filled, reassign, target-unavailable, approve, manual-only, 409-conflict, cross-request, exact-notification。
- `/worker/tasks`：default, transfer, pending, collaboration, return, revoked-collaboration, legacy-capability。
- `/admin/emergencies`：default, unclaimed, empty, pending-review, confirm-review, exclude-review, zero-claimable, double-duty。
- `/duty/emergencies`：default, detail, claimed, race-loser-revocation, handover。

## 组件验收

待收录：本轮两个操作组件已登记候选规范与真实消费关系。回归：实际共享组件/路由模板AST、原目录、调度、维修工、险情和值班页面浏览器同状态核验。
- `DirectorySelect`：扩展复用；`design.md §8.2`；实际消费：repair-web/src/views/admin/AdminTicketsView.vue、repair-web/src/views/admin/AdminDispatchView.vue、repair-web/src/components/AdminDirectoryLayout.vue、repair-web/src/views/admin/DispatchTaskOperations.vue、repair-web/src/views/worker/WorkerTaskOperations.vue、repair-web/src/views/ProductionEmergencyView.vue。
- `AdminEmptyState`：扩展复用；`docs/pending-specs/AdminEmptyState.md`；实际消费：repair-web/src/views/admin/AdminTicketsView.vue、repair-web/src/views/admin/AdminDispatchView.vue、repair-web/src/views/worker/WorkerTasksView.vue、repair-web/src/views/admin/DispatchTaskOperations.vue、repair-web/src/views/ProductionEmergencyView.vue、repair-web/src/components/NoticeList.vue。
- `AdminDirectoryLayout`：扩展复用；`docs/pending-specs/AdminDirectoryLayout.md`；实际消费：repair-web/src/views/admin/AdminTicketsView.vue。
- `AdminLayout`：扩展复用；`docs/pending-specs/AdminLayout.md`；实际消费：/admin/tickets/:id([0-9]+)?、/admin/dispatch、/worker/tasks、/admin/emergencies、/duty/emergencies。
- `TicketInformation`：扩展复用；`docs/pending-specs/TicketInformation.md`；实际消费：repair-web/src/views/admin/AdminTicketsView.vue、repair-web/src/views/worker/WorkerTasksView.vue。
- `TicketTimeline`：扩展复用；`docs/pending-specs/TicketTimeline.md`；实际消费：repair-web/src/views/admin/AdminTicketsView.vue、repair-web/src/views/worker/WorkerTasksView.vue。
- `UserAvatar`：直接复用；`design.md §8.14`；实际消费：repair-web/src/views/admin/AdminDispatchView.vue、repair-web/src/views/admin/AdminLayout.vue。
- `AdminPage`：直接复用；`docs/pending-specs/AdminPage.md`；实际消费：repair-web/src/views/admin/AdminDispatchView.vue、repair-web/src/views/worker/WorkerTasksView.vue、repair-web/src/components/AdminDirectoryLayout.vue、repair-web/src/views/EmergencyView.vue、repair-web/src/views/ProductionEmergencyView.vue。
- `DispatchTaskOperations`：新增组件；`docs/pending-specs/DispatchTaskOperations.md`；实际消费：repair-web/src/views/admin/AdminDispatchView.vue。
- `OrderRow`：直接复用；`docs/pending-specs/OrderRow.md`；实际消费：repair-web/src/views/worker/WorkerTasksView.vue。
- `TicketRepairProgress`：直接复用；`docs/pending-specs/TicketRepairProgress.md`；实际消费：repair-web/src/views/worker/WorkerTasksView.vue。
- `TicketChatEntry`：直接复用；`docs/pending-specs/TicketChatEntry.md`；实际消费：repair-web/src/views/worker/WorkerTasksView.vue。
- `TicketChatPanel`：直接复用；`docs/pending-specs/TicketChatPanel.md`；实际消费：repair-web/src/views/worker/WorkerTasksView.vue。
- `WorkerTaskOperations`：新增组件；`docs/pending-specs/WorkerTaskOperations.md`；实际消费：repair-web/src/views/worker/WorkerTasksView.vue。
- `EmergencyView`：直接复用；`design.md §8.8`；实际消费：repair-web/src/views/EmergencyEntryView.vue。
- `ProductionEmergencyView`：直接复用；`design.md §8.8`；实际消费：repair-web/src/views/EmergencyEntryView.vue。
- `AdminDialogHeading`：直接复用；`design.md §8.8`；实际消费：repair-web/src/views/admin/AdminLayout.vue、repair-web/src/views/ProductionEmergencyView.vue、repair-web/src/components/AdminHeader.vue、repair-web/src/components/NotificationCenter.vue。
- `AdminHeader`：直接复用；`docs/pending-specs/AdminHeader.md`；实际消费：repair-web/src/views/admin/AdminLayout.vue。
- `MobileWorkspaceTabs`：直接复用；`docs/pending-specs/MobileWorkspaceTabs.md`；实际消费：repair-web/src/views/admin/AdminLayout.vue。
- `PrivateTicketImage`：直接复用；`docs/pending-specs/PrivateTicketImage.md`；实际消费：repair-web/src/components/TicketInformation.vue、repair-web/src/components/TicketTimeline.vue、repair-web/src/components/TicketChatPanel.vue。
- `ThemeToggle`：直接复用；`design.md §8.10`；实际消费：repair-web/src/components/AdminHeader.vue。
- `NotificationCenter`：直接复用；`docs/pending-specs/NotificationCenter.md`；实际消费：repair-web/src/components/AdminHeader.vue。
- `NoticeList`：扩展复用；`docs/pending-specs/NoticeList.md`；实际消费：repair-web/src/components/NotificationCenter.vue。
- `AdminTicketsView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDrawer, element-plus:ElInput, element-plus:ElTag。
- `AdminDispatchView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElTag。
- `WorkerTasksView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput, element-plus:ElRadio, element-plus:ElRadioGroup, element-plus:ElTag。
- `DirectorySelect.vue`：@iconify/vue:Icon, element-plus:ElPopover。
- `AdminEmptyState.vue`：@iconify/vue:Icon。
- `AdminDirectoryLayout.vue`：@iconify/vue:Icon, element-plus:ElPagination。
- `AdminLayout.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElDrawer, element-plus:ElDropdown, element-plus:ElDropdownItem, element-plus:ElDropdownMenu, element-plus:ElTooltip。
- `DispatchTaskOperations.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput。
- `OrderRow.vue`：@iconify/vue:Icon, element-plus:ElTag。
- `TicketRepairProgress.vue`：@iconify/vue:Icon。
- `TicketChatEntry.vue`：@iconify/vue:Icon。
- `TicketChatPanel.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElInput。
- `WorkerTaskOperations.vue`：element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput。
- `EmergencyView.vue`：element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput, element-plus:ElTag, element-plus:ElOption, element-plus:ElSelect。
- `ProductionEmergencyView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElDropdown, element-plus:ElDropdownItem, element-plus:ElDropdownMenu, element-plus:ElImage, element-plus:ElImageViewer, element-plus:ElInput。
- `AdminDialogHeading.vue`：@iconify/vue:Icon。
- `AdminHeader.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog。
- `MobileWorkspaceTabs.vue`：@iconify/vue:Icon。
- `PrivateTicketImage.vue`：element-plus:ElDialog。
- `ThemeToggle.vue`：@iconify/vue:Icon。
- `NotificationCenter.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog。
- `NoticeList.vue`：@iconify/vue:Icon, element-plus:ElButton。

## 视觉问题与结果

- 状态徽章初次截取遇进入动画未完成；改为实际可见性与透明度稳定后重新采集，所有徽章可见。非产品缺陷。
- 未将旧用户确认覆盖或使用旧图冒充当前实拍。真实业务数据零采集。

## B5 用户确认

18:03:16 用户本人明确确认当前交付功能手测通过；随后技术门独立闭合。详见 [原话记录](用户验收-20261228.md)。UI 技术PASS和本人ACCEPTED按照实际时间与范围区分。
