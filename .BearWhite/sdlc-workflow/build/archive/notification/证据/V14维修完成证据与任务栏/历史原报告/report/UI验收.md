# 用户端框架与提交报修 UI 验收

**现行状态：P1 共享通知改动后的历史技术复验 PASS。** 本文旧日期、用户原确认和验收结论均仅为历史记录；不代表用户已接受本轮版本。

## 对照与调整
按 [单色版](../首页提案/单色版/首页.html) 和 §3.1 实现。移动端底栏常驻，提交按钮随表单滚动。已修正常见问题的图文错行。工单历史、AI 和消息仅验入口，未接入业务服务。

|状态|1440|768|390|320|
|---|---|---|---|---|
|home|[查看](视觉截图/portal/home-1440.png)|[查看](视觉截图/portal/home-768.png)|[查看](视觉截图/portal/home-390.png)|[查看](视觉截图/portal/home-320.png)|
|orders|[查看](视觉截图/portal/orders-1440.png)|[查看](视觉截图/portal/orders-768.png)|[查看](视觉截图/portal/orders-390.png)|[查看](视觉截图/portal/orders-320.png)|
|ai|[查看](视觉截图/portal/ai-1440.png)|[查看](视觉截图/portal/ai-768.png)|[查看](视觉截图/portal/ai-390.png)|[查看](视觉截图/portal/ai-320.png)|
|messages|[查看](视觉截图/portal/messages-1440.png)|[查看](视觉截图/portal/messages-768.png)|[查看](视觉截图/portal/messages-390.png)|[查看](视觉截图/portal/messages-320.png)|
|help|[查看](视觉截图/portal/help-1440.png)|[查看](视觉截图/portal/help-768.png)|[查看](视觉截图/portal/help-390.png)|[查看](视觉截图/portal/help-320.png)|
|me|[查看](视觉截图/portal/me-1440.png)|[查看](视觉截图/portal/me-768.png)|[查看](视觉截图/portal/me-390.png)|[查看](视觉截图/portal/me-320.png)|
|default|[查看](视觉截图/portal/default-1440.png)|[查看](视觉截图/portal/default-768.png)|[查看](视觉截图/portal/default-390.png)|[查看](视觉截图/portal/default-320.png)|
|dark|[查看](视觉截图/portal/dark-1440.png)|[查看](视觉截图/portal/dark-768.png)|[查看](视觉截图/portal/dark-390.png)|[查看](视觉截图/portal/dark-320.png)|
|error|[查看](视觉截图/portal/error-1440.png)|[查看](视觉截图/portal/error-768.png)|[查看](视觉截图/portal/error-390.png)|[查看](视觉截图/portal/error-320.png)|
|success|[查看](视觉截图/portal/success-1440.png)|[查看](视觉截图/portal/success-768.png)|[查看](视觉截图/portal/success-390.png)|[查看](视觉截图/portal/success-320.png)|

## 组件验收

真实 AST 模板和路由引用（229关系、34库控件），按P2共享组件变化更新。旧用户接受仅原版范围，旧V12无聊天能力保持入口隐藏；新候选仍待收录。真实隔离浏览器回归结果 PASS，技术通过不代签。

| 组件 | 实际使用方 | 处理方式 | 规范 / 待收录 | 理由 |
|---|---|---|---|---|
| UserLayout | /user/report；/user/home；/user/help；/user/ai；/user/me；/user/orders/:id? | 新增组件 | docs/pending-specs/UserLayout.md | 报修人独立导航和草稿生命周期 |
| OrderRow | repair-web/src/views/user/UserHomeView.vue；repair-web/src/views/user/UserOrdersView.vue | 抽离复用 | docs/pending-specs/OrderRow.md | 实际报修/维修工作区复用工单行模板；维修任务的真实状态和长标题按角色上下文展示。 |
| TicketInformation | repair-web/src/views/user/UserOrdersView.vue | 抽离复用 | docs/pending-specs/TicketInformation.md | 真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 |
| TicketTimeline | repair-web/src/views/user/UserOrdersView.vue | 抽离复用 | docs/pending-specs/TicketTimeline.md | 真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 |
| TicketChatEntry | repair-web/src/views/user/UserOrdersView.vue | 抽离复用 | docs/pending-specs/TicketChatEntry.md | 真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 |
| TicketChatPanel | repair-web/src/views/user/UserOrdersView.vue | 抽离复用 | docs/pending-specs/TicketChatPanel.md | 真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 |
| ThemeToggle | repair-web/src/views/user/UserLayout.vue | 直接复用 | design.md §8.10 | 共用主题偏好与切换动画 |
| NotificationCenter | repair-web/src/views/user/UserLayout.vue | 直接复用 | docs/pending-specs/NotificationCenter.md | 从真实AdminHeader或UserLayout承载唯一通知模态，worker context不访问管理导入，保留代际标读和旧能力兼容。 |
| PrivateTicketImage | repair-web/src/components/TicketInformation.vue；repair-web/src/components/TicketChatPanel.vue | 抽离复用 | docs/pending-specs/PrivateTicketImage.md | 真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。 |
| AdminDialogHeading | repair-web/src/components/NotificationCenter.vue | 直接复用 | design.md §8.8 | 使用项目登记的共享组件与统一通知入口，避免本页面重复实现。 |
| NoticeList | repair-web/src/components/NotificationCenter.vue | 直接复用 | docs/pending-specs/NoticeList.md | 三端 NotificationCenter 统一承载紧凑通知列表，保留同一阅读与角色跳转语义。 |
| AdminEmptyState | repair-web/src/components/NoticeList.vue | 直接复用 | docs/pending-specs/AdminEmptyState.md | 使用项目登记的共享组件与统一通知入口，避免本页面重复实现。 |

### 实际组件库控件

| 页面 | 实际解析的库控件 |
|---|---|
| repair-web/src/views/user/ReportView.vue | @iconify/vue:Icon；element-plus:ElAlert；element-plus:ElButton；element-plus:ElDialog；element-plus:ElForm；element-plus:ElFormItem；element-plus:ElInput；element-plus:ElRadioGroup；element-plus:ElTag；element-plus:ElOption；element-plus:ElRadioButton；element-plus:ElSelect；element-plus:ElUpload |
| repair-web/src/views/user/UserHomeView.vue | element-plus:ElCollapse；element-plus:ElCollapseItem；@iconify/vue:Icon；element-plus:ElButton；element-plus:ElSkeleton |
| repair-web/src/views/user/UserOrdersView.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElDialog；element-plus:ElInput；element-plus:ElSkeleton；element-plus:ElTag；element-plus:ElOption；element-plus:ElSelect；element-plus:ElDatePicker；element-plus:ElConfigProvider |
| repair-web/src/views/user/UserLayout.vue | @iconify/vue:Icon；element-plus:ElDropdown；element-plus:ElDropdownItem；element-plus:ElDropdownMenu |
| repair-web/src/views/user/OrderRow.vue | @iconify/vue:Icon；element-plus:ElTag |
| repair-web/src/components/TicketChatEntry.vue | @iconify/vue:Icon |
| repair-web/src/components/TicketChatPanel.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElInput |
| repair-web/src/components/ThemeToggle.vue | @iconify/vue:Icon |
| repair-web/src/components/NotificationCenter.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElDialog |
| repair-web/src/components/PrivateTicketImage.vue | element-plus:ElDialog |
| repair-web/src/components/AdminDialogHeading.vue | @iconify/vue:Icon |
| repair-web/src/components/NoticeList.vue | @iconify/vue:Icon；element-plus:ElButton |
| repair-web/src/components/AdminEmptyState.vue | @iconify/vue:Icon |

[逐组件实际引用及证据核对](P2工单沟通历史兼容复验.json)。

## 自动化记录
ESLint、Prettier、Stylelint、Vue Token 检查通过。构建通过，有大包警告。Vitest 47 项通过，Edge report.spec.ts 四种宽度均通过（24.7 秒）。使用模拟 API，未验证真实数据库和设备软键盘。

## progress 共享入口复核
仅工单子路由、用户布局、回执和资产登记有增量。保留原验收范围和截图。已检查角色守卫单测、用户端四档页面、管理分类入口和用户管理布局回归。未重跑真实登录写操作。

## 提交报修校验间距复核
仅报修页错误提示改为随内容排版。Edge 模拟接口在 1440、768、390、320px 均通过，故障描述与分类提示距下方内容至少 8px。截图见 report/证据/视觉截图/validation-review/validation-*.png。原验收范围不变。

## B 版提交页复核
用户对两版设计稿明确选择“B”。对照 [B 版设计稿](../提交页提案/B1440.png)，桌面四张卡片，手机单列并保留底部安全空间。截图位于视觉截图/layout-b，default 为初始表单，summary 为采纳建议后，validation 为必填校验，dark、error、success 分别记录深色、失败和回执。原有截图仅对应此前验收。

## 优先级滑块
按用户要求将三档选择改为滑动指示器，仍复用 ElRadioGroup 和 ElRadioButton。未新增组件。Edge 1440、768、390、320px 验证点击紧急、拖到低、方向键回到普通，摘要分别显示 4、72、24 小时。截图在视觉截图/priority-slider。

## 报修输入焦点复核
仅在组合控件外层获得焦点时移除内层重复轮廓。Edge 使用模拟接口，在 1440、768、390、320px 打开校验失败的楼栋搜索，验证选项可见、内层无轮廓且圆角外框仍有焦点阴影。四项均通过，见 report.spec.ts。

## 提交回执改版
按用户反馈收窄并居中回执。ReportView 直接复用 Icon、ElTag、ElButton 和原有附件预览，无新增候选。Edge 四档回归覆盖成功弹窗、回执地址、附件名称、查看工单和再报一单。深浅色截图见视觉截图/receipt。

## 提交成功回执弹窗复测

回执直接作为提交成功弹窗；取消中转步骤。1440/768/390/320 宽度分别验证查看工单、再报一单、关闭、Esc，再进入无旧回执。记录与截图见 [回执弹窗复测](receipt-modal-regression-20261220.json)；本轮不记录新的人工视觉验收。

## 维修进度区改版复测

状态卡合并维修人；处理记录按最新在前，保留真实动作、人员、备注及时间。Edge 四档工单与四档报修通过。工单当前设计和实际页面已复查，见 progress 归档。详见[浏览器证据](../../progress/证据/维修进度区-浏览器复测.json)。

## 状态筛选分段控件

桌面紧凑左对齐，手机五等分并保留触控大小。状态和筛选查询逻辑不变。八项浏览器回归通过，实际页面待视觉复查。

按红框补验双栏：状态筛选从左卡片内容起点到终点铺满，其他布局规则不变，四档工单与四档报修回归通过。

切换有结果、无结果再返回时，状态筛选条和选项宽度不跳变；保留双栏内宽与窄屏五等分。四档工单与四档报修回归通过。

工单的日期面板以 ElConfigProvider 局部应用简体中文，年月、周标题和导航提示使用中文，不改日期筛选数据格式；320px 下面板也保持在视口内。


## 自动派单路由影响复测

保留原视觉验收；新增路由与共享侧栏变更后的 [三档入口复测](../../dispatch/证据/路由复测.json) 和 [自动化记录](../../dispatch/证据/验证记录.json)。未扩大原功能范围。

## 2026-12-27 P0 历史门禁快照

报修 B 版表单、退化预填、附件、校验和回执；同时复查报修人首页及关联入口。抽看 390px 回执，编号、工单信息、再报与查看入口完整。 当前机器复验状态为 **PASS**；既有设计确认范围不变，不代表用户已验收当前快照。 三档 1440/768/390，共 64 张纳入结构化快照。使用隔离模拟响应，未连接业务数据库。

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
