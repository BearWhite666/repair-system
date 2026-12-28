# P1 统一通知中心 UI 技术验收

本文件记录 B3 技术对照，**不是用户 B5 签收或正式服务接入**。常规回归使用 Edge 12639 隔离 Vite，API 和 WebSocket 使用合成夹具。另有 Edge 12640 接真实隔离服务的证据，两类结果分别保存。

## 设计对照

三端沿用原管理模态框的尺寸令牌、背景、关闭位置、行高及焦点样式；用户确认原型中的铃铛、未读、全部已读和简短通知等已落地。原型的聊天、工单图文布局及返工表单是后续 P2/P3，不用假数据伪装。报修端既有 `/user/messages` 跳原页面占位已替换为打开共享模态的兼容跳转。原 V11 列表点击精确工单不标读；现仅在明确代次能力且目标实际成功读取时自动标读该条本人通知，不执行业务动作。

| 入口 | 角色 | 实拍 |
| --- | --- | --- |
| `/user/orders/:id?` | reporter | 1440/768/390/320：浅色与深色各实拍一张 |
| `/worker/tasks` | worker | 1440/768/390/320：浅色与深色各实拍一张 |
| `/admin/dispatch` | admin | 1440/768/390/320：浅色与深色各实拍一张 |
| `/duty/emergencies` | duty | 1440/768/390/320：浅色与深色各实拍一张 |

32 张实拍由浏览器实际截图并校验无横向溢出；标准视口 24 张进入图谱，320 附加图通过文件与执行证据关联。长合成险情号可换行，时间不会推挤标读按钮；未读徽标使用亮暗主题状态令牌和无障碍文字。管理员导入仍只在实际导入队列有内容时显示，也不计入真实未读。

## 组件验收

### 项目组件与已审查使用位置

| 项目组件 | 实际消费者 | 处理 | 规范及待收录 |
|---|---|---|---|
| OrderRow | repair-web/src/views/user/UserOrdersView.vue；repair-web/src/views/worker/WorkerTasksView.vue | 扩展复用：报修原路由默认行为保留，维修任务传实际目标路由、状态摘要与新任务提示。 | docs/pending-specs/OrderRow.md |
| UserLayout | /user/orders/:id?；/user/me/history/:id?；/user/me；/user/me/profile；/user/me/security | 直接复用：保持既有布局、样式和交互，未复制重复实现。 | docs/pending-specs/UserLayout.md |
| TicketInformation | repair-web/src/views/user/UserOrdersView.vue；repair-web/src/views/worker/WorkerTasksView.vue | 抽离复用：双端实际共享同一组件与授权结果，沿用原Token和独立角色交互。 | docs/pending-specs/TicketInformation.md |
| TicketTimeline | repair-web/src/views/user/UserOrdersView.vue；repair-web/src/views/worker/WorkerTasksView.vue | 抽离复用：双端实际共享同一组件与授权结果，沿用原Token和独立角色交互。 | docs/pending-specs/TicketTimeline.md |
| TicketRepairProgress | repair-web/src/views/user/UserOrdersView.vue；repair-web/src/views/worker/WorkerTasksView.vue | 抽离复用：按当事人工单状态渲染点线节点，报修人和维修工直接挂载同一组件。 | docs/pending-specs/TicketRepairProgress.md |
| TicketChatEntry | repair-web/src/views/user/UserOrdersView.vue；repair-web/src/views/worker/WorkerTasksView.vue | 新增组件：双端实际共享同一组件与授权结果，沿用原Token和独立角色交互。 | docs/pending-specs/TicketChatEntry.md |
| TicketChatPanel | repair-web/src/views/user/UserOrdersView.vue；repair-web/src/views/worker/WorkerTasksView.vue | 新增组件：双端实际共享同一组件与授权结果，沿用原Token和独立角色交互。 | docs/pending-specs/TicketChatPanel.md |
| AdminPage | repair-web/src/views/worker/WorkerTasksView.vue；repair-web/src/views/admin/AdminDispatchView.vue；repair-web/src/views/profile/PersonalCenterView.vue；repair-web/src/views/EmergencyView.vue；repair-web/src/views/ProductionEmergencyView.vue | 直接复用：保持既有布局、样式和交互，未复制重复实现。 | docs/pending-specs/AdminPage.md |
| AdminEmptyState | repair-web/src/views/worker/WorkerTasksView.vue；repair-web/src/views/admin/AdminDispatchView.vue；repair-web/src/views/ProductionEmergencyView.vue；repair-web/src/components/NoticeList.vue | 直接复用：保持既有布局、样式和交互，未复制重复实现。 | docs/pending-specs/AdminEmptyState.md |
| AdminLayout | /worker/tasks；/worker/me/history；/admin/dispatch；/duty/emergencies；/admin/me/profile；/admin/me/security；/worker/me；/worker/me/profile；/worker/me/security | 扩展复用：三父路由真实共用同一侧栏、抽屉、顶栏、资料与安全退出；根据工作区和角色过滤。 | docs/pending-specs/AdminLayout.md |
| UserAvatar | repair-web/src/views/admin/AdminDispatchView.vue；repair-web/src/views/profile/PersonalCenterView.vue；repair-web/src/views/user/UserLayout.vue；repair-web/src/views/admin/AdminLayout.vue；repair-web/src/components/AccountProfilePanel.vue | 直接复用：保持既有布局、样式和交互，未复制重复实现。 | design.md §8.14 |
| DirectorySelect | repair-web/src/views/admin/AdminDispatchView.vue；repair-web/src/views/ProductionEmergencyView.vue | 直接复用：保持既有布局、样式和交互，未复制重复实现。 | design.md §8.2 |
| EmergencyView | repair-web/src/views/EmergencyEntryView.vue | 直接复用：保持既有布局、样式和交互，未复制重复实现。 | design.md §8.8 |
| ProductionEmergencyView | repair-web/src/views/EmergencyEntryView.vue | 直接复用：保持既有布局、样式和交互，未复制重复实现。 | design.md §8.8 |
| AccountProfilePanel | repair-web/src/views/profile/PersonalCenterView.vue | 抽离复用：三角色直接共享本人的头像与联系方式表单；身份字段只读，复用系统表单和按钮。 | docs/pending-specs/AccountProfilePanel.md |
| PasswordForm | repair-web/src/views/profile/PersonalCenterView.vue | 抽离复用：抽取首次改密原表单，账号安全沿用相同真实接口、规则与反馈；不错误清除普通旧密码错误的会话。 | docs/pending-specs/PasswordForm.md |
| ThemeToggle | repair-web/src/views/user/UserLayout.vue；repair-web/src/components/AdminHeader.vue | 直接复用：保持既有布局、样式和交互，未复制重复实现。 | design.md §8.10 |
| NotificationCenter | repair-web/src/views/user/UserLayout.vue；repair-web/src/components/AdminHeader.vue | 抽离复用：共享控制台头部按当前工作区指定角色；报修独立壳复用同一组件，任务和值班不重复渲染。 | docs/pending-specs/NotificationCenter.md |
| MobileWorkspaceTabs | repair-web/src/views/user/UserLayout.vue；repair-web/src/views/admin/AdminLayout.vue | 抽离复用：报修和维修复用同一移动底栏组件，唯一“我”入口；维修值班入口保留资格检查。 | docs/pending-specs/MobileWorkspaceTabs.md |
| PrivateTicketImage | repair-web/src/components/TicketInformation.vue；repair-web/src/components/TicketTimeline.vue；repair-web/src/components/TicketChatPanel.vue | 新增组件：双端实际共享同一组件与授权结果，沿用原Token和独立角色交互。 | docs/pending-specs/PrivateTicketImage.md |
| AdminDialogHeading | repair-web/src/views/admin/AdminLayout.vue；repair-web/src/views/ProductionEmergencyView.vue；repair-web/src/components/NotificationCenter.vue；repair-web/src/components/AdminHeader.vue | 直接复用：保持既有布局、样式和交互，未复制重复实现。 | design.md §8.8 |
| AdminHeader | repair-web/src/views/admin/AdminLayout.vue | 扩展复用：同一常驻顶栏按上下文展示标题、帮助和同一通知入口，管理端原逻辑保持。 | docs/pending-specs/AdminHeader.md |
| NoticeList | repair-web/src/components/NotificationCenter.vue | 扩展复用：原列表保留主题和已读反馈，增加本地授权目标及分页宿主。 | docs/pending-specs/NoticeList.md |

### 直接使用的库控件

- UserOrdersView.vue：Icon、ElButton、ElDialog、ElInput、ElSkeleton、ElTag、ElOption、ElSelect、ElDatePicker、ElConfigProvider。
- WorkerTasksView.vue：Icon、ElButton、ElDialog、ElInput、ElRadio、ElRadioGroup、ElTag。
- AdminDispatchView.vue：Icon、ElButton、ElTag。
- PersonalCenterView.vue：Icon、ElButton、ElTag。
- OrderRow.vue：Icon、ElTag。
- UserLayout.vue：Icon、ElDropdown、ElDropdownItem、ElDropdownMenu。
- TicketRepairProgress.vue：Icon。
- TicketChatEntry.vue：Icon。
- TicketChatPanel.vue：Icon、ElButton、ElInput。
- AdminEmptyState.vue：Icon。
- AdminLayout.vue：Icon、ElButton、ElDialog、ElDrawer、ElDropdown、ElDropdownItem、ElDropdownMenu、ElTooltip。
- DirectorySelect.vue：Icon、ElPopover。
- EmergencyView.vue：ElButton、ElDialog、ElInput、ElTag、ElOption、ElSelect。
- ProductionEmergencyView.vue：Icon、ElButton、ElDialog、ElDropdown、ElDropdownItem、ElDropdownMenu、ElImage、ElImageViewer、ElInput。
- AccountProfilePanel.vue：ElButton、ElForm、ElFormItem、ElInput。
- PasswordForm.vue：Icon、ElButton、ElForm、ElFormItem、ElInput。
- ThemeToggle.vue：Icon。
- NotificationCenter.vue：Icon、ElButton、ElDialog。
- MobileWorkspaceTabs.vue：Icon。
- PrivateTicketImage.vue：ElDialog。
- AdminDialogHeading.vue：Icon。
- AdminHeader.vue：Icon、ElButton、ElDialog。
- NoticeList.vue：Icon、ElButton。

候选规范继续待收录；使用 AST 查验真实模板/父路由引用，交互和原始画面回归另外列证。

### V17 工单增量共享复用回归（技术复拍）

- 复拍原状态/视口 152 张；实际全量 Playwright、前端门及静态复用证据见 [复拍索引](../../dispatch/证据/V17-B3-历史专项复拍/复拍索引.json)。历史用户确认保留，不冒充新签收。
- 待收录/回归：原页面真实共享组件与候选规范逐项核对，新增操作组件按能力控制，不新增伪入口。
- `OrderRow`：扩展复用；规范 `docs/pending-specs/OrderRow.md`。
- `UserLayout`：直接复用；规范 `docs/pending-specs/UserLayout.md`。
- `TicketInformation`：抽离复用；规范 `docs/pending-specs/TicketInformation.md`。
- `TicketTimeline`：抽离复用；规范 `docs/pending-specs/TicketTimeline.md`。
- `TicketRepairProgress`：抽离复用；规范 `docs/pending-specs/TicketRepairProgress.md`。
- `TicketChatEntry`：新增组件；规范 `docs/pending-specs/TicketChatEntry.md`。
- `TicketChatPanel`：新增组件；规范 `docs/pending-specs/TicketChatPanel.md`。
- `AdminPage`：直接复用；规范 `docs/pending-specs/AdminPage.md`。
- `AdminEmptyState`：直接复用；规范 `docs/pending-specs/AdminEmptyState.md`。
- `AdminLayout`：扩展复用；规范 `docs/pending-specs/AdminLayout.md`。
- `WorkerTaskOperations`：新增组件；规范 `docs/pending-specs/WorkerTaskOperations.md`。
- `UserAvatar`：直接复用；规范 `design.md §8.14`。
- `DirectorySelect`：直接复用；规范 `design.md §8.2`。
- `DispatchTaskOperations`：新增组件；规范 `docs/pending-specs/DispatchTaskOperations.md`。
- `EmergencyView`：直接复用；规范 `design.md §8.8`。
- `ProductionEmergencyView`：直接复用；规范 `design.md §8.8`。
- `AccountProfilePanel`：抽离复用；规范 `docs/pending-specs/AccountProfilePanel.md`。
- `PasswordForm`：抽离复用；规范 `docs/pending-specs/PasswordForm.md`。
- `ThemeToggle`：直接复用；规范 `design.md §8.10`。
- `NotificationCenter`：抽离复用；规范 `docs/pending-specs/NotificationCenter.md`。
- `MobileWorkspaceTabs`：抽离复用；规范 `docs/pending-specs/MobileWorkspaceTabs.md`。
- `PrivateTicketImage`：新增组件；规范 `docs/pending-specs/PrivateTicketImage.md`。
- `AdminDialogHeading`：直接复用；规范 `design.md §8.8`。
- `AdminHeader`：扩展复用；规范 `docs/pending-specs/AdminHeader.md`。
- `NoticeList`：扩展复用；规范 `docs/pending-specs/NoticeList.md`。
- `UserOrdersView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput, element-plus:ElSkeleton, element-plus:ElTag, element-plus:ElOption, element-plus:ElSelect, element-plus:ElDatePicker, element-plus:ElConfigProvider。
- `WorkerTasksView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput, element-plus:ElRadio, element-plus:ElRadioGroup, element-plus:ElTag。
- `AdminDispatchView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElTag。
- `PersonalCenterView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElTag。
- `OrderRow.vue`：@iconify/vue:Icon, element-plus:ElTag。
- `UserLayout.vue`：@iconify/vue:Icon, element-plus:ElDropdown, element-plus:ElDropdownItem, element-plus:ElDropdownMenu。
- `TicketRepairProgress.vue`：@iconify/vue:Icon。
- `TicketChatEntry.vue`：@iconify/vue:Icon。
- `TicketChatPanel.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElInput。
- `AdminEmptyState.vue`：@iconify/vue:Icon。
- `AdminLayout.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElDrawer, element-plus:ElDropdown, element-plus:ElDropdownItem, element-plus:ElDropdownMenu, element-plus:ElTooltip。
- `WorkerTaskOperations.vue`：element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput。
- `DirectorySelect.vue`：@iconify/vue:Icon, element-plus:ElPopover。
- `DispatchTaskOperations.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput。
- `EmergencyView.vue`：element-plus:ElButton, element-plus:ElDialog, element-plus:ElInput, element-plus:ElTag, element-plus:ElOption, element-plus:ElSelect。
- `ProductionEmergencyView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog, element-plus:ElDropdown, element-plus:ElDropdownItem, element-plus:ElDropdownMenu, element-plus:ElImage, element-plus:ElImageViewer, element-plus:ElInput。
- `AccountProfilePanel.vue`：element-plus:ElButton, element-plus:ElForm, element-plus:ElFormItem, element-plus:ElInput。
- `PasswordForm.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElForm, element-plus:ElFormItem, element-plus:ElInput。
- `ThemeToggle.vue`：@iconify/vue:Icon。
- `NotificationCenter.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog。
- `MobileWorkspaceTabs.vue`：@iconify/vue:Icon。
- `PrivateTicketImage.vue`：element-plus:ElDialog。
- `AdminDialogHeading.vue`：@iconify/vue:Icon。
- `AdminHeader.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElDialog。
- `NoticeList.vue`：@iconify/vue:Icon, element-plus:ElButton。


## 自动化与范围

前端 Lint、格式、Stylelint、Token 与 production build 均通过；Vitest 57/57。标准响应式、暗色、320 长号、准确跳转、旧接口兼容、多标签换号、快照全读、重连、失败重试及空态、同目标强制重查、手机返回保留筛选、权限重投影，Playwright 49/49，原始执行见本目录 JSON。

## 真实隔离链路

合成工单 91016 在 Edge 12640、Java 18081、MySQL 11317 与隔离 RabbitMQ vhost 实跑：管理员派单 → 被派维修工收到真实 WebSocket 通知 → 从通知准确打开任务并提交维修完成 → 报修人收到真实 WebSocket 通知 → 单条显式标读成功并从通知回到已在查看的同一单，详情出现“确认完成”。未点击业务确认；无关维修工没有该通知。另只读重入验证左列表、右详情及处理记录重新查询，状态一致为“待确认”。证据见[真实链路](前端真实隔离链路-91016/真实链路证据.json)与[只读重查](前端真实隔离链路-91016/同详情只读复查.json)。此前 91011 的同工单旧状态失败证据原样保留。

后续同目标刷新扩展到管理、维修任务、值班和管理险情，并补手机筛选返回、重新开放弹窗时重取权限投影；这部分用最终 49 条中的专门用例验证，未将合成夹具误作真实中间件。权限变化无通知修订时，已打开模态仍可能暂时显示之前合法的摘要，重开或刷新会重新投影，业务目标打开时始终重新鉴权。没有改运行中的正常服务或数据库。本文件不代表 B5 签收。


## V12 已读清除独立增量技术验收

本次仍为技术 PASS，原 V11 正式接入证明及旧基线不变，未部署 V12、不写真实通知，原用户 B5 尚未签收。前端 dismissalEnabled 明确开启且服务端有效全量已读计数时才出现操作；旧 V11/V10 无单条清除、无“清除全部已读”、无删除接口调用。已读单条及顶部批清共享原组件、32px 操作及主题 Token，确认采用原 AdminDialogHeading / ElDialog / ElButton，禁止重复提交；未读及导入无删除入口。

实际 V12 浏览器 4 入口 × 4 视口 × 2 主题，各观察列表/二次确认两张，另 V11 兼容 32 张，合计96张。1440/768/390 进入结构化审阅，320 额外实拍已抽看亮色列表和暗色确认；短标题无单字换行、按钮可达、焦点可归还。错误保留原行，删除不触发路由或工单状态，批量范围绑定打开确认时的服务端快照，后读、新到和补报新代次均保留。

- 前端静态、构建、60/60 单测；Edge 12639 合成 87/87 + 补充 2/2（清空后的真实空态、焦点和确认期间切账号）。
- Edge 12640 → 隔离 Java 18091 / MySQL V12 DIRECT，三个合成会话真实鉴权，单条及批清第二同账号会话实际收到变化帧，取消不写、本人未读及另一账号已读不变。4 阶段通过，未用真实正常服务账号或数据库，也未以此冒充 RabbitMQ。
- 完整结果、截图与指纹见 [V12 独立前端证据](V12已读清除/前端对照结论.md)。旧 V11 主报告与当时设计另存于 [V11 原始技术快照](V12已读清除/V11原始技术快照/)，原 V11 旧截图及运行验收证据仍保持原路径。


## V12 查看成功后标读（20:03:29 新用户反馈）

本次只修改真实通知查看的读态时机。进入精确、已授权目标并实际获得内容才使用既有单条标读及本次新增的可选代次保护。打开铃铛、导入、权限拒绝、未成功导航及切账号不标读，已读重复查看不重发，新补报和其他业务状态不变。前端明确识别 readGenerationEnabled 能力；旧 V11/旧 V12 的原手动已读保留，不发送无代次保护的自动请求。

当前隔离定向 Edge 16/16（精确路径、3 角色工单、2 角色险情、同目标、拒绝、旧协议、导入、失败、冲突、取消、重复）；四入口四视口深浅实拍 32/32，64 张最新截图，打开或取消不发送已读。ESLint、格式、Stylelint、Token检查、Vue typecheck/Vite build、Vitest60/60 均通过。原 V12 全量89条与真实4阶段证据原样保留，未把它们冒充本次重新执行。新代码仍待用户正式查看验收。
[本次完整前端对照与证据](V12查看后标读/前端对照结论.md)，[原V12技术快照](V12查看后标读/V12原始技术快照/)。


## 维修工统一控制台（20:29:32 用户确认增量）

已按用户确认原参考和真实管理端共享结构实现，原 V12 技术报告完整保存。AdminLayout由 /admin、/worker、/duty 父路由真实加载，AdminHeader仅在共享壳出现一次，维修端确有WORKER角色才出现任务入口，正式值班资格由服务端判断；兼任维修上下文不展示/调用导入。左任务列表与授权右详情双栏，移动单栏；最新授权详情更新同页同ID状态、失权不保留旧行。退出按原确认流程，修复提示层键盘拦截。原报修与管理样式基线保留，本次历史代理专项真实复核且新证据同列，不宣称旧图为本次新截图。

本次隔离合成主专项32/32，终版四宽两路由视觉16/16，补充窄屏险情详情4/4（不同运行阶段，不累计为唯一用例），前端静态/Token与61/61单测通过。42张当期真实页面、铃铛、移动列表与详情实拍替代维修端、值班端原独立壳图；320/390正常标题宽/高与返回按钮可读，未只以无横溢冒充视觉通过。原管理、报修截图为保留基线，新真实角色/历史交互复验另见专项。
[完整当前技术证据及图片SHA](维修工统一控制台/前端对照结论.md)，[上一轮原V12技术快照](维修工统一控制台/统一前原V12技术快照/)。

## P2 双端工单详情/沟通技术验证（21:10:20用户确认）

新工单详情、现场图、原状态操作、处理记录及真实沟通按当前权限；未派与旧后端能力不存在时不造入口。P2最末真实Edge合成及受影响原功能28/28，实际真实隔离12641→Java18101专用工单96111双端图文及两个同账号设备独立未读/WS/铃铛精确跳会话，刷新持久化、非本人拒绝六阶段通过。66/66 Vitest，静态和构建均PASS。初轮分页首未读误滚问题已复现与修复，不隐去早期失败。此次不等于P1签收、不等于V13正式部署。

[本次详细证据](P2双端沟通/前端对照结论.md)，[前一版原V12技术快照](P2双端沟通/P2前原V12技术快照/)。

独立窄屏首屏阻断已修复：17/17，320/390两角色亮暗实际三控件首屏内；[阻断修正详细截图](P2双端沟通/窄屏首屏修正/对照结论.md)。旧V12及原快照保持。

## V14 局部技术复验

当前真实组件关系230。前端隔离19/19、历史同状态18/18、真实独立双轮图文及险情提交后只读复核2/2，静态与66单测均PASS。正式仍V13，P1和新功能本人验收未完成。 证据：.BearWhite/sdlc-workflow/build/archive/notification/证据/V14维修完成证据与任务栏/前端对照结论.md；原报告快照：.BearWhite/sdlc-workflow/build/archive/notification/证据/V14维修完成证据与任务栏/V14前原V13技术快照。

## 任务分组与双端进度技术复验

本轮对本报告的 72 个受影响截图引用按既有路线、状态和视口重新采集。 原用户确认范围保留。见[隔离浏览器专项](任务分组与双端进度/历史受影响浏览器专项.json)及[同状态实拍清单](任务分组与双端进度/历史重拍清单.json)。

### 组件验收补充 · 返工照片

维修工完成维修与报修人维修未解决直接复用 ElDialog、ElInput、ElButton（design.md §8.8、§8.2、§8.1），采用相同三行文本域、原生图片选择和本地缩略图，保留各自必填条件；返工在提交时上传，完工仍按原流程上传。双方直接复用 TicketTimeline，嵌套 PrivateTicketImage，返工按动作显示独立标题，沿用原候选规范。没有新增候选组件。桌面与窄屏实拍、历史工单和弹窗回归见[验证结果](任务分组与双端进度/返工照片复验.json)，原用户确认不扩展。

### 组件验收 · 报修人紧急入口
UserOrdersView 在工单号同行直接复用 ElButton link（design.md §8.1）及 Iconify ph:warning，原 ElDialog（§8.8）承载说明。无新候选。已派单入口和未解除险情补报均复验，320px 仍保留完整编号，四宽实拍见[桌面](任务分组与双端进度/report-entry-1440.png)、[平板](任务分组与双端进度/report-entry-768.png)、[手机](任务分组与双端进度/report-entry-390.png)、[小屏](任务分组与双端进度/report-entry-320.png)。


## V15 三角色个人中心与双端历史工单

已对技术范围完成独立 Edge 12/12、三宽页面 30/30、当前工单双角色 6/6 以及前端单测 70/70；旧服务能力缺失和临时资料失败、状态分页另有 3/3 专项。使用项目实际页面和合成业务接口，不是现有数据库的实写结果。

[技术对照](V15个人中心-开发验收/前端技术对照.md) · [历史技术快照](V15个人中心-开发验收/V15变更前技术快照/) · [30 张实拍](V15个人中心-门禁实拍/结果.json) · [6 张当前工单实拍](V15个人中心-当前工单实拍/结果.json)

本次为技术证据，不代替正式运行的证据和用户 B5 接受。

## V16 紧急照片定向复验

在禁止访问真实 API / WebSocket 的静态夹具中重拍 12 个同路由、同状态、同宽度的相关证据。其余 140 个截图引用保留原版本，不声明为本次重拍；既有用户验收未修改。

技术证据：[复验范围.json](V16紧急现场照片-前端复验/复验范围.json)。


## 工单与险情前端技术复验（2026-12-28）

串行 Edge 回归覆盖报修人当前工单、历史工单与值班通知入口。自动确认展示使用服务端截止时间，原版本仍标记暂停时保留对应提示；超时后进入历史仍可查看和补报未解除险情。险情详情中现场照片按轮次显示。

本轮同状态重拍并更新 0 个截图引用。专项目录另附九张场景图，原截图及原用户验收保留。

### 组件验收补充

工单详情直接复用 TicketInformation、TicketRepairProgress 与 TicketTimeline，附件仍经原嵌套 PrivateTicketImage 处理。工单动作和图片预览沿用 Element Plus ElButton、ElDialog（design.md §8.1、§8.8）；险情工作台沿用已登记的控件与图标。组件继续使用 docs/pending-specs 中现有候选规范，本轮无新增候选。

复用检查和相关页面回归结果见[视觉对照](../../progress/证据/工单与险情前端技术复验/视觉对照.md)及[运行结果](../../progress/证据/工单与险情前端技术复验/运行结果.json)。

### PR #12 测试维护

跨标签会话切换测试使用当前页面的源，保留禁止误删断言。仅调整测试，页面与本人验收范围不变。执行结果见 [PR 检查](https://github.com/BearWhite666/repair-system/pull/12/checks)。
