# 我的工单 UI 验收

**现行状态：P1 共享通知改动后的历史技术复验 PASS。** 本文旧日期、用户原确认和验收结论均仅为历史记录；不代表用户已接受本轮版本。

对照功能设计 §3.1，Edge 模拟接口。1440px 双列，768、390、320px 进入独立详情。截图见视觉截图下 default、detail、dark、pending、empty、error、home 系列。320px 为补充检查。已核对深浅主题、未派单、长描述、越权、筛选无匹配和失败重试。关闭标签入场动画避免首帧状态缺失。沟通服务、未读数和图片发送归 chat，当前只展示维修工。

## 组件验收

### V15 当前实际渲染关系

下列为当前路由与控件 AST 频项，原历史验收意见保留。

- OrderRow 抽离复用 docs/pending-specs/OrderRow.md: repair-web/src/views/user/UserOrdersView.vue, repair-web/src/views/user/UserHomeView.vue
- UserLayout 直接复用 docs/pending-specs/UserLayout.md: /user/orders/:id?, /user/home
- TicketInformation 抽离复用 docs/pending-specs/TicketInformation.md: repair-web/src/views/user/UserOrdersView.vue
- TicketTimeline 抽离复用 docs/pending-specs/TicketTimeline.md: repair-web/src/views/user/UserOrdersView.vue
- TicketRepairProgress 抽离复用 docs/pending-specs/TicketRepairProgress.md: repair-web/src/views/user/UserOrdersView.vue
- TicketChatEntry 抽离复用 docs/pending-specs/TicketChatEntry.md: repair-web/src/views/user/UserOrdersView.vue
- TicketChatPanel 抽离复用 docs/pending-specs/TicketChatPanel.md: repair-web/src/views/user/UserOrdersView.vue
- UserAvatar 直接复用 design.md §8.14: repair-web/src/views/user/UserLayout.vue
- ThemeToggle 直接复用 design.md §8.10: repair-web/src/views/user/UserLayout.vue
- NotificationCenter 直接复用 docs/pending-specs/NotificationCenter.md: repair-web/src/views/user/UserLayout.vue
- MobileWorkspaceTabs 直接复用 docs/pending-specs/MobileWorkspaceTabs.md: repair-web/src/views/user/UserLayout.vue
- PrivateTicketImage 抽离复用 docs/pending-specs/PrivateTicketImage.md: repair-web/src/components/TicketInformation.vue, repair-web/src/components/TicketTimeline.vue, repair-web/src/components/TicketChatPanel.vue
- AdminDialogHeading 直接复用 design.md §8.8: repair-web/src/components/NotificationCenter.vue
- NoticeList 直接复用 docs/pending-specs/NoticeList.md: repair-web/src/components/NotificationCenter.vue
- AdminEmptyState 直接复用 docs/pending-specs/AdminEmptyState.md: repair-web/src/components/NoticeList.vue

- UserOrdersView.vue: Icon, ElButton, ElDialog, ElInput, ElSkeleton, ElTag, ElOption, ElSelect, ElDatePicker, ElConfigProvider
- UserHomeView.vue: ElCollapse, ElCollapseItem, Icon, ElSkeleton
- OrderRow.vue: Icon, ElTag
- UserLayout.vue: Icon, ElDropdown, ElDropdownItem, ElDropdownMenu
- TicketRepairProgress.vue: Icon
- TicketChatEntry.vue: Icon
- TicketChatPanel.vue: Icon, ElButton, ElInput
- ThemeToggle.vue: Icon
- NotificationCenter.vue: Icon, ElButton, ElDialog
- MobileWorkspaceTabs.vue: Icon
- PrivateTicketImage.vue: ElDialog
- AdminDialogHeading.vue: Icon
- NoticeList.vue: Icon, ElButton
- AdminEmptyState.vue: Icon


当前真实230条AST引用核对，候选规范待收录；原用户验收不改，实际回归及旧报告见本次V14局部证据。

| 组件 | 实际使用 | 处理 | 规范 | 回归 |
| --- | --- | --- | --- | --- |
| OrderRow | repair-web/src/views/user/UserOrdersView.vue；repair-web/src/views/user/UserHomeView.vue | 抽离复用：实际报修/维修工作区复用工单行模板；维修任务的真实状态和长标题按角色上下文展示。 | docs/pending-specs/OrderRow.md | 最新实际渲染及回归证据 |
| UserLayout | /user/orders/:id?；/user/home | 直接复用：保持同一用户导航和主题 | docs/pending-specs/UserLayout.md | 最新实际渲染及回归证据 |
| TicketInformation | repair-web/src/views/user/UserOrdersView.vue | 抽离复用：真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 | docs/pending-specs/TicketInformation.md | 最新实际渲染及回归证据 |
| TicketTimeline | repair-web/src/views/user/UserOrdersView.vue | 抽离复用：真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 | docs/pending-specs/TicketTimeline.md | 最新实际渲染及回归证据 |
| TicketChatEntry | repair-web/src/views/user/UserOrdersView.vue | 抽离复用：真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 | docs/pending-specs/TicketChatEntry.md | 最新实际渲染及回归证据 |
| TicketChatPanel | repair-web/src/views/user/UserOrdersView.vue | 抽离复用：真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 | docs/pending-specs/TicketChatPanel.md | 最新实际渲染及回归证据 |
| ThemeToggle | repair-web/src/views/user/UserLayout.vue | 直接复用：共用主题偏好与切换动画 | design.md §8.10 | 最新实际渲染及回归证据 |
| NotificationCenter | repair-web/src/views/user/UserLayout.vue | 直接复用：从真实AdminHeader或UserLayout承载唯一通知模态，worker context不访问管理导入，保留代际标读和旧能力兼容。 | docs/pending-specs/NotificationCenter.md | 最新实际渲染及回归证据 |
| PrivateTicketImage | repair-web/src/components/TicketInformation.vue；repair-web/src/components/TicketTimeline.vue；repair-web/src/components/TicketChatPanel.vue | 抽离复用：真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 | docs/pending-specs/PrivateTicketImage.md | 最新实际渲染及回归证据 |
| AdminDialogHeading | repair-web/src/components/NotificationCenter.vue | 直接复用：使用项目登记的共享组件与统一通知入口，避免本页面重复实现。 | design.md §8.8 | 最新实际渲染及回归证据 |
| NoticeList | repair-web/src/components/NotificationCenter.vue | 直接复用：三端 NotificationCenter 统一承载紧凑通知列表，保留同一阅读与角色跳转语义。 | docs/pending-specs/NoticeList.md | 最新实际渲染及回归证据 |
| AdminEmptyState | repair-web/src/components/NoticeList.vue | 直接复用：使用项目登记的共享组件与统一通知入口，避免本页面重复实现。 | docs/pending-specs/AdminEmptyState.md | 最新实际渲染及回归证据 |
| TicketRepairProgress | repair-web/src/views/user/UserOrdersView.vue | 抽离复用：通过实际状态展示点线进度。 | docs/pending-specs/TicketRepairProgress.md | 隔离浏览器同状态回归见本轮专项 |

### 直接使用的库控件

- TicketRepairProgress.vue：Icon。

- UserOrdersView.vue：Icon、ElButton、ElDialog、ElInput、ElSkeleton、ElTag、ElOption、ElSelect、ElDatePicker、ElConfigProvider。
- UserHomeView.vue：ElCollapse、ElCollapseItem、Icon、ElButton、ElSkeleton。
- OrderRow.vue：Icon、ElTag。
- UserLayout.vue：Icon、ElDropdown、ElDropdownItem、ElDropdownMenu。
- TicketChatEntry.vue：Icon。
- TicketChatPanel.vue：Icon、ElButton、ElInput。
- ThemeToggle.vue：Icon。
- NotificationCenter.vue：Icon、ElButton、ElDialog。
- PrivateTicketImage.vue：ElDialog。
- AdminDialogHeading.vue：Icon。
- NoticeList.vue：Icon、ElButton。
- AdminEmptyState.vue：Icon。

### V17 工单增量共享复用回归（技术复拍）

- 复拍原状态/视口 28 张；实际全量 Playwright、前端门及静态复用证据见 [复拍索引](../../dispatch/证据/V17-B3-历史专项复拍/复拍索引.json)。历史用户确认保留，不冒充新签收。
- 待收录/回归：原页面真实共享组件与候选规范逐项核对，新增操作组件按能力控制，不新增伪入口。
- `OrderRow`：抽离复用；规范 `docs/pending-specs/OrderRow.md`。
- `UserLayout`：直接复用；规范 `docs/pending-specs/UserLayout.md`。
- `TicketInformation`：抽离复用；规范 `docs/pending-specs/TicketInformation.md`。
- `TicketTimeline`：抽离复用；规范 `docs/pending-specs/TicketTimeline.md`。
- `TicketRepairProgress`：抽离复用；规范 `docs/pending-specs/TicketRepairProgress.md`。
- `TicketChatEntry`：抽离复用；规范 `docs/pending-specs/TicketChatEntry.md`。
- `TicketChatPanel`：抽离复用；规范 `docs/pending-specs/TicketChatPanel.md`。
- `UserAvatar`：直接复用；规范 `design.md §8.14`。
- `ThemeToggle`：直接复用；规范 `design.md §8.10`。
- `NotificationCenter`：直接复用；规范 `docs/pending-specs/NotificationCenter.md`。
- `MobileWorkspaceTabs`：直接复用；规范 `docs/pending-specs/MobileWorkspaceTabs.md`。
- `PrivateTicketImage`：抽离复用；规范 `docs/pending-specs/PrivateTicketImage.md`。
- `AdminDialogHeading`：直接复用；规范 `design.md §8.8`。
- `NoticeList`：直接复用；规范 `docs/pending-specs/NoticeList.md`。
- `AdminEmptyState`：直接复用；规范 `docs/pending-specs/AdminEmptyState.md`。
- `UserOrdersView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput, element-plus:ElSkeleton, element-plus:ElTag, element-plus:ElOption, element-plus:ElSelect, element-plus:ElDatePicker, element-plus:ElConfigProvider。
- `UserHomeView.vue`：element-plus:ElCollapse, element-plus:ElCollapseItem, @iconify/vue:Icon, element-plus:ElSkeleton。
- `OrderRow.vue`：@iconify/vue:Icon, element-plus:ElTag。
- `UserLayout.vue`：@iconify/vue:Icon, element-plus:ElDropdown, element-plus:ElDropdownItem, element-plus:ElDropdownMenu。
- `TicketRepairProgress.vue`：@iconify/vue:Icon。
- `TicketChatEntry.vue`：@iconify/vue:Icon。
- `TicketChatPanel.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElInput。
- `ThemeToggle.vue`：@iconify/vue:Icon。
- `NotificationCenter.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog。
- `MobileWorkspaceTabs.vue`：@iconify/vue:Icon。
- `PrivateTicketImage.vue`：element-plus:ElDialog。
- `AdminDialogHeading.vue`：@iconify/vue:Icon。
- `NoticeList.vue`：@iconify/vue:Icon, element-plus:ElButton。
- `AdminEmptyState.vue`：@iconify/vue:Icon。


## 自动化
ESLint、Prettier、Stylelint、Token、Vitest 和 Edge 工单与报修用例通过。浏览器覆盖模拟数据，后端权限另用 MockMvc 验证。

## 维修进度区改版复测

状态卡合并维修人；处理记录按最新在前，保留真实动作、人员、备注及时间。Edge 四档工单与四档报修通过。实行用户已确认设计，实际页面待用户视觉复查。详见[浏览器证据](维修进度区-浏览器复测.json)。

## 状态筛选分段控件

桌面紧凑左对齐，手机五等分并保留触控大小。状态和筛选查询逻辑不变。八项浏览器回归通过，实际页面待视觉复查。

按红框补验双栏：状态筛选从左卡片内容起点到终点铺满，其他布局规则不变，四档工单与四档报修回归通过。

切换有结果、无结果再返回时，状态筛选条和选项宽度不跳变；保留双栏内宽与窄屏五等分。四档工单与四档报修回归通过。

工单的日期面板以 ElConfigProvider 局部应用简体中文，年月、周标题和导航提示使用中文，不改日期筛选数据格式；320px 下面板也保持在视口内。

## 用户：实际页面复查通过

2026-12-20 14:27 回复「完成」，见[复查记录](用户复查记录.md)。冷启动性能和生产联调仍未通过验证。


## 自动派单路由影响复测

保留原视觉验收；新增路由与共享侧栏变更后的 [三档入口复测](../../dispatch/证据/路由复测.json) 和 [自动化记录](../../dispatch/证据/验证记录.json)。未扩大原功能范围。

## 2026-12-27 P0 历史门禁快照

工单列表和详情的分栏/单栏、筛选、倒序历史、中文日历，以及待确认、退回、险情阻挡自动确认。抽看 390px 工单列表，状态和底栏均可见。 当前机器复验状态为 **PASS**；历史用户确认及其截图保留原范围，不代表用户已验收当前快照。 三档 1440/768/390，共 28 张纳入结构化快照。使用隔离模拟响应，未连接业务数据库。

[本轮浏览器、静态检查与组件复用核对](P0历史快照-核对.json)。沿用原「组件验收」的组件、库控件和方案，不新增组件或规范；当前源码直接引用检查为 208 条渲染关系、6 份组件记录通过。


## P1 通知共享入口历史技术回归

现技术 PASS，源指纹与新实拍已重核；历史确认范围保留在 [逐字节变更前报告](P1通知接入前-UI验收.json)、[原文](P1通知接入前-UI验收.md)。本次不是用户对 P1 的新接受。详见 [技术核对](P1历史技术复验.json)。


## P1 V12 删除已读增量：历史页面兼容复验

旧版技术验收原文件已逐字保留为 [V12前JSON](P1-V12前-UI验收.json) 与 [原文](P1-V12前-UI验收.md)。现行技术 PASS 仅覆盖隔离V11无删除能力、V10原模态和关联历史回归。受影响视觉状态同夹具重拍，其余经源边界与实测验证复用原图，原用户确认不扩大、不代签。详见 [完整影响和复验核对](P1-V12历史兼容复验.json)。


## P1 V12 查看成功后标读微增量：历史页面兼容复验

旧版技术验收原文件已逐字保留为 [查看标读前JSON](P1-V12查看标读前-UI验收.json) 与 [原文](P1-V12查看标读前-UI验收.md)。现行技术 PASS 覆盖隔离新能力精确授权查看后标读、失败不标，V11/旧V12及V10无能力手动兼容与原模态和历史回归。原查看不标读是历史语义，不再用于判定新能力。受影响视觉状态同夹具重拍，其余经源边界与实测验证复用原图，原用户确认不扩大、不代签。详见 [完整影响和复验核对](P1-V12查看标读历史复验.json)。


## P1 维修工统一控制台历史复验

旧技术报告逐字保留：[原JSON](P1-worker-shell前-UI验收.json)、[原文](P1-worker-shell前-UI验收.md)。现行六模块独立真实隔离浏览器、共享角色菜单和新旧通知行为技术PASS，受影响状态真实重拍，历史用户确认不扩大。详见[复验核对](P1-worker-shell历史技术复验.json)。


## P2 工单内沟通旧 V12 兼容复验

旧版[结构化报告](P2工单沟通前-UI验收.json)、[原文](P2工单沟通前-UI验收.md)逐字保存；新实际共享组件结构、旧V12聊天能力缺失且伪造深链不显示/调用聊天，原通知与险情业务不变。实际浏览器、组件AST、截图与指纹复核见[兼容复验](P2工单沟通历史兼容复验.json)，既有用户验收范围保留，不替代P2个人验收。

## V14 局部技术复验

当前真实组件关系230。原本人确认与旧全部证据保留。实际被影响状态的定向18/18中对应场景通过；本报告实际同名替换截图25项。 证据：.BearWhite/sdlc-workflow/build/archive/notification/证据/V14维修完成证据与任务栏/前端对照结论.md；原报告快照：.BearWhite/sdlc-workflow/build/archive/notification/证据/V14维修完成证据与任务栏/历史原报告/progress。

## 任务分组与双端进度历史技术复验

本轮对本报告的 25 个受影响截图引用按既有路线、状态和视口重新采集。 原用户确认范围保留。见[隔离浏览器专项](../../../notification/证据/任务分组与双端进度/历史受影响浏览器专项.json)及[同状态实拍清单](../../../notification/证据/任务分组与双端进度/历史重拍清单.json)。

### V15 个人中心公共布局定向复验（2026-12-28）

- 使用实际 Chromium 浏览器驱动当前 Vite 静态页面，业务请求由测试夹具接管，禁止转发 API/WebSocket；未启动独立完整应用，也未访问真实业务数据。
- 同路由、同状态、同宽度重拍 28 个截图引用；其余 0 个既有引用按原版本保留，未将旧图声明为本轮实拍。原用户确认及验收意见不变。
- 当前源文件变化、截图哈希和本轮浏览器实测结果见 [V15 历史复验证据](V15历史同状态复验.json)。这是技术回归，不是用户验收签字。

## V16 紧急照片定向复验

在禁止访问真实 API / WebSocket 的静态夹具中重拍 25 个同路由、同状态、同宽度的相关证据。其余 3 个截图引用保留原版本，不声明为本次重拍；既有用户验收未修改。

技术证据：[复验范围.json](../../../notification/证据/V16紧急现场照片-前端复验/复验范围.json)。


## 工单与险情前端技术复验（2026-12-28）

串行 Edge 回归覆盖我的工单列表、详情、历史跳转和自动确认展示。自动确认展示使用服务端截止时间，原版本仍标记暂停时保留对应提示；超时后进入历史仍可查看和补报未解除险情。险情详情中现场照片按轮次显示。

本轮同状态重拍并更新 25 个截图引用。专项目录另附九张场景图，原截图及原用户验收保留。

### 组件验收补充

工单详情直接复用 TicketInformation、TicketRepairProgress 与 TicketTimeline，附件仍经原嵌套 PrivateTicketImage 处理。工单动作和图片预览沿用 Element Plus ElButton、ElDialog（design.md §8.1、§8.8）；险情工作台沿用已登记的控件与图标。组件继续使用 docs/pending-specs 中现有候选规范，本轮无新增候选。

复用检查和相关页面回归结果见[视觉对照](工单与险情前端技术复验/视觉对照.md)及[运行结果](工单与险情前端技术复验/运行结果.json)。
