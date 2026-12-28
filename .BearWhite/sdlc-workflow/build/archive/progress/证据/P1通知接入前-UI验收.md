# 我的工单 UI 验收

对照功能设计 §3.1，Edge 模拟接口。1440px 双列，768、390、320px 进入独立详情。截图见视觉截图下 default、detail、dark、pending、empty、error、home 系列。320px 为补充检查。已核对深浅主题、未派单、长描述、越权、筛选无匹配和失败重试。关闭标签入场动画避免首帧状态缺失。沟通服务、未读数和图片发送归 chat，当前只展示维修工。

## 组件验收

### 险情演练增量核对

本轮仅核对共享路由、组件登记与演练模式条件分支。原截图、验收范围与结论不变。未重验全部历史功能。 UserOrdersView.vue 演练入口直接复用 ElInput、ElDialog（design.md §8.2、§8.8），补充描述回归通过，见 dispatch 险情浏览器联调记录。
- 直接复用 UserLayout.vue（docs/pending-specs/UserLayout.md），保留用户端导航与草稿，使用 Icon、ElDropdown、ElDropdownMenu、ElDropdownItem，嵌套直接复用 ThemeToggle.vue（design.md §8.10），使用 Icon。

- OrderRow.vue 在 UserHomeView.vue 与 UserOrdersView.vue 中抽离复用，统一分类图标、状态和选中反馈，使用 Icon、ElTag。候选待收录 docs/pending-specs/OrderRow.md。
- UserOrdersView.vue 页面专属，使用 Icon、ElButton、ElDatePicker、ElConfigProvider、ElOption、ElSelect、ElSkeleton、ElTag。UserHomeView.vue 使用 Icon、ElSkeleton、ElButton、ElCollapse、ElCollapseItem。首页、工单与报修回执在四档宽度回归通过。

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
