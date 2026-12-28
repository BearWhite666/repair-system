# 故障分类与角色工作区 UI 验收

**现行状态：P1 共享通知改动后的历史技术复验 PASS。** 本文旧日期、用户原确认和验收结论均仅为历史记录；不代表用户已接受本轮版本。

2026-12-19 技术复验 **PASS**。分类列表和用户管理共用标题与导航。窄屏操作区换行，创建、冲突与确认弹窗可操作。角色入口三档共 18 项通过。

1440、768、390px 下原问题对应状态的最低边界对比度为 /admin/categories 4.44∶1，均达到 3∶1。修复前的测量保留在 [结构化记录](UI验收.json) 的 issues 中。默认输入边框使用明暗主题令牌，成功态使用成功前景色。

[Edge 交互与测量](ui-recheck-browser.json)共 46 张截图，未发现页面横向溢出或未解析的描述引用。采用本地模拟接口，未扩展历史用户验收或 B5 范围。

[角色工作区证据](ui-recheck-role.json)


## 组件验收

真实 AST 模板和路由引用（229关系、34库控件），按P2共享组件变化更新。旧用户接受仅原版范围，旧V12无聊天能力保持入口隐藏；新候选仍待收录。真实隔离浏览器回归结果 PASS，技术通过不代签。

| 组件 | 实际使用方 | 处理方式 | 规范 / 待收录 | 理由 |
|---|---|---|---|---|
| DirectorySelect | repair-web/src/views/admin/CategoryView.vue | 直接复用 | design.md §8.2 | 复用用户管理每页条数选择。 |
| AdminDialogHeading | repair-web/src/views/admin/CategoryView.vue；repair-web/src/views/admin/AdminLayout.vue；repair-web/src/components/AdminHeader.vue；repair-web/src/components/NotificationCenter.vue | 直接复用 | design.md §8.8 | 个人资料、退出、通知和帮助共用标题与说明。分类新增编辑弹窗沿用用户管理标题。 |
| AdminPage | repair-web/src/views/admin/CategoryView.vue；repair-web/src/views/worker/WorkerTasksView.vue | 抽离复用 | docs/pending-specs/AdminPage.md | 统一独立页面边界，嵌入时省略页面壳。 |
| AdminLayout | /admin/categories；/worker/tasks | 直接复用 | docs/pending-specs/AdminLayout.md | 管理端与已授权维修工工作区共用实际AdminLayout父壳、侧栏、移动抽屉、主题、个人资料与退出，不复制外壳。 |
| OrderRow | repair-web/src/views/worker/WorkerTasksView.vue | 扩展复用 | docs/pending-specs/OrderRow.md | 实际报修/维修工作区复用工单行模板；维修任务的真实状态和长标题按角色上下文展示。 |
| AdminEmptyState | repair-web/src/views/worker/WorkerTasksView.vue；repair-web/src/components/NoticeList.vue | 抽离复用 | docs/pending-specs/AdminEmptyState.md | 共享通知列表使用统一的无通知空态。 |
| TicketInformation | repair-web/src/views/worker/WorkerTasksView.vue | 抽离复用 | docs/pending-specs/TicketInformation.md | 真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 |
| TicketTimeline | repair-web/src/views/worker/WorkerTasksView.vue | 抽离复用 | docs/pending-specs/TicketTimeline.md | 真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 |
| TicketChatEntry | repair-web/src/views/worker/WorkerTasksView.vue | 抽离复用 | docs/pending-specs/TicketChatEntry.md | 真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 |
| TicketChatPanel | repair-web/src/views/worker/WorkerTasksView.vue | 抽离复用 | docs/pending-specs/TicketChatPanel.md | 真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 |
| UserLayout | /user/report | 直接复用 | docs/pending-specs/UserLayout.md | 报修人独立导航和草稿生命周期 |
| UserAvatar | repair-web/src/views/admin/AdminLayout.vue | 直接复用 | design.md §8.14 | 账号区与个人资料使用同一头像规则。 |
| AdminHeader | repair-web/src/views/admin/AdminLayout.vue | 抽离复用 | docs/pending-specs/AdminHeader.md | 实际共享同一顶栏和通知入口；按当前工作区上下文显示帮助/身份，不扩大角色权限。 |
| PrivateTicketImage | repair-web/src/components/TicketInformation.vue；repair-web/src/components/TicketChatPanel.vue | 抽离复用 | docs/pending-specs/PrivateTicketImage.md | 真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 |
| ThemeToggle | repair-web/src/views/user/UserLayout.vue；repair-web/src/components/AdminHeader.vue | 直接复用 | design.md §8.10 | 由共享顶栏统一切换并记住明暗主题。 |
| NotificationCenter | repair-web/src/views/user/UserLayout.vue；repair-web/src/components/AdminHeader.vue | 直接复用 | docs/pending-specs/NotificationCenter.md | 从真实AdminHeader或UserLayout承载唯一通知模态，worker context不访问管理导入，保留代际标读和旧能力兼容。 |
| NoticeList | repair-web/src/components/NotificationCenter.vue | 抽离复用 | docs/pending-specs/NoticeList.md | 三端 NotificationCenter 统一承载紧凑通知列表，保留同一阅读与角色跳转语义。 |

### 实际组件库控件

| 页面 | 实际解析的库控件 |
|---|---|
| repair-web/src/views/admin/CategoryView.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElDialog；element-plus:ElForm；element-plus:ElFormItem；element-plus:ElInput；element-plus:ElPagination；element-plus:ElRadio；element-plus:ElRadioGroup；element-plus:ElSkeleton；element-plus:ElSkeletonItem；element-plus:ElTag |
| repair-web/src/views/worker/WorkerTasksView.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElDialog；element-plus:ElRadio；element-plus:ElRadioGroup；element-plus:ElTag |
| repair-web/src/views/user/ReportView.vue | @iconify/vue:Icon；element-plus:ElAlert；element-plus:ElButton；element-plus:ElDialog；element-plus:ElForm；element-plus:ElFormItem；element-plus:ElInput；element-plus:ElRadioGroup；element-plus:ElTag；element-plus:ElOption；element-plus:ElRadioButton；element-plus:ElSelect；element-plus:ElUpload |
| repair-web/src/views/UnavailableWorkspaceView.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElEmpty |
| repair-web/src/components/DirectorySelect.vue | @iconify/vue:Icon；element-plus:ElPopover |
| repair-web/src/components/AdminDialogHeading.vue | @iconify/vue:Icon |
| repair-web/src/views/admin/AdminLayout.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElDialog；element-plus:ElDrawer；element-plus:ElDropdown；element-plus:ElDropdownItem；element-plus:ElDropdownMenu；element-plus:ElTooltip |
| repair-web/src/views/user/OrderRow.vue | @iconify/vue:Icon；element-plus:ElTag |
| repair-web/src/components/AdminEmptyState.vue | @iconify/vue:Icon |
| repair-web/src/components/TicketChatEntry.vue | @iconify/vue:Icon |
| repair-web/src/components/TicketChatPanel.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElInput |
| repair-web/src/views/user/UserLayout.vue | @iconify/vue:Icon；element-plus:ElDropdown；element-plus:ElDropdownItem；element-plus:ElDropdownMenu |
| repair-web/src/components/AdminHeader.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElDialog |
| repair-web/src/components/PrivateTicketImage.vue | element-plus:ElDialog |
| repair-web/src/components/ThemeToggle.vue | @iconify/vue:Icon |
| repair-web/src/components/NotificationCenter.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElDialog |
| repair-web/src/components/NoticeList.vue | @iconify/vue:Icon；element-plus:ElButton |

[逐组件实际引用及证据核对](P2工单沟通历史兼容复验.json)。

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


## 自动派单路由影响复测

保留原视觉验收；新增路由与共享侧栏变更后的 [三档入口复测](../../dispatch/证据/路由复测.json) 和 [自动化记录](../../dispatch/证据/验证记录.json)。未扩大原功能范围。


## 2026-12-26 Python 非 UI 变更复核未完成

本轮 mock 采集完成24张截图，但1440/768/390三档 dialogs 均未找到照明 cell，且角色工作区旧模拟夹具未覆盖 /api/tickets，脚本停止。失败发生在既有 UI 回归范围，未变更故障分类源码、测试断言或旧验收指纹。新失败证据见 python-quality-20261226-browser.json 与 .BearWhite/sdlc-workflow/build/archive/dispatch/证据/Python工程质量/ui-recheck.json；该模块 strict-ui 源指纹 GAP 暂保留。

## 2026-12-27 P0 历史门禁快照

分类三档含新建/编辑/确认/错误，390px 三个行操作可依序聚焦且无横向溢出。另复测维修工工作区、入口权限与报修，工作区拒绝只表示未授权访问管理端。 当前机器复验状态为 **PASS**；既有设计确认范围不变，不代表用户已验收当前快照。 三档 1440/768/390，共 75 张纳入结构化快照。使用隔离模拟响应，未连接业务数据库。

[本轮浏览器、静态检查与组件复用核对](P0历史快照-核对.json)。沿用原「组件验收」的组件、库控件和方案，不新增组件或规范；当前源码直接引用检查为 208 条渲染关系、6 份组件记录通过。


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
