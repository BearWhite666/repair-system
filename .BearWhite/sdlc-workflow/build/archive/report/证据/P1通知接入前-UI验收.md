# 用户端框架与提交报修 UI 验收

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

### 险情演练增量核对

本轮仅核对共享路由、组件登记与演练模式条件分支。原截图、验收范围与结论不变。未重验全部历史功能。 UserOrdersView.vue 演练入口直接复用 ElInput、ElDialog（design.md §8.2、§8.8），补充描述回归通过，见 dispatch 险情浏览器联调记录。
- B 版直接复用 ReportView.vue 内的表单、附件和回执控件，未新增候选组件。摘要为页面专属的描述列表，沿用 design.md §8.3 卡片。UserLayout 和 ThemeToggle 不变，导航、草稿、主题回归通过。


- OrderRow.vue 在 UserHomeView.vue 与 UserOrdersView.vue 中抽离复用，统一分类图标、状态和选中反馈，使用 Icon、ElTag。候选待收录 docs/pending-specs/OrderRow.md。
- UserOrdersView.vue 页面专属，使用 Icon、ElButton、ElDatePicker、ElConfigProvider、ElOption、ElSelect、ElSkeleton、ElTag。UserHomeView.vue 使用 Icon、ElSkeleton、ElButton、ElCollapse、ElCollapseItem。首页、工单与报修回执在四档宽度回归通过。

- UserLayout.vue 为新增组件，七个用户路由通过父路由复用，适配独立导航与草稿保留。待收录规范 docs/pending-specs/UserLayout.md。直接使用 Icon、ElDropdown、ElDropdownMenu、ElDropdownItem。直接复用 ThemeToggle.vue（design.md §8.10），嵌套 Icon，共享主题偏好。
- UserHomeView.vue 页面专属，使用 Icon、ElButton、ElCollapse、ElCollapseItem。ReportView.vue 页面专属，使用 Icon、ElForm、ElFormItem、ElInput、ElSelect、ElOption、ElRadioGroup、ElRadioButton、ElButton、ElUpload、ElAlert、ElDialog、ElTag，保留表单校验、上传反馈与回执。
- 回归覆盖用户首页、四个入口、个人页、离开再返回时的报修描述保留、预填、非法附件、成功上传和回执。管理端未变，本轮未跑管理端全量浏览器测试。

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
