# 自动派单 · 新版界面复查

- 已按确认的桌面双栏、手机独立派单与维修工任务卡落地；规则、数据库与 API 未改。旧版截图为历史记录，不代表当前界面。
- Edge 四档共 8 项，附加共享后台导航 9 项、维修工落地及键盘退出 6 项；Vitest 52 项。深色、折叠分数、手机返回焦点、列表变空的筛选位置均已复测。该段保留当时复测范围。

## 用户确认 · 2026-12-26

用户在隔离演练后明确回复「页面验收通过，继续做第三步小模型分流测试」。本次 B3 确认对应当前险情正式页面，包括报修和原单升级入口、管理员审核与纠正、值班岗接管。下文所列旧轮次复测记录保留其历史范围。

## 组件验收

### 险情演练增量核对

EmergencyView.vue 在管理员和授权值班路由直接复用 AdminPage（docs/pending-specs/AdminPage.md，待收录），沿用调度页间距和响应式标题。管理员通过 AdminLayout 嵌套复用 AdminHeader、UserAvatar、ThemeToggle；报修入口沿用 UserLayout。ReportView.vue 和 UserOrdersView.vue 复用原表单与详情，直接复用 ElButton、ElDialog、ElInput、ElTag、ElSelect、ElOption、Icon、ElAlert、ElButton、ElDialog、ElForm、ElFormItem、ElInput、ElRadioGroup、ElTag、ElOption、ElRadioButton、ElSelect、ElUpload（design.md §8.1、8.2、8.5、8.8、8.12）。演练视图页面专属，未新增待收录组件。三档宽度回归通过，含补报、接管、纠正弹窗及 409 草稿恢复。见[浏览器联调](险情浏览器联调.json)。已纳入本轮险情页面验收。

| 组件 | 处理方式 | 规范／待收录 | 理由 |
|---|---|---|---|
| OrderRow | 直接复用 | docs/pending-specs/OrderRow.md | 保持已验收的交互和主题。 |
| DirectorySelect | 直接复用 | design.md §8.2 | 保持已验收的交互和主题。 |
| BuildingTreeSelect | 直接复用 | docs/pending-specs/BuildingTreeSelect.md | 保持已验收的交互和主题。 |
| AdminDialogHeading | 直接复用 | design.md §8.8 | 保持已验收的交互和主题。 |
| AdminPage | 直接复用 | docs/pending-specs/AdminPage.md | 保持已验收的交互和主题。 |
| AdminDirectoryLayout | 直接复用 | docs/pending-specs/AdminDirectoryLayout.md | 维修工配置与用户管理共享标题、选中栏、表格外框与分页。 |
| DispatchNotices | 抽离复用 | docs/pending-specs/DispatchNotices.md | 管理端浅底次级入口和维修端铃铛共享通知能力，浮层不影响布局。 |
| UserLayout | 直接复用 | docs/pending-specs/UserLayout.md | 保持已验收的交互和主题。 |
| AdminLayout | 直接复用 | docs/pending-specs/AdminLayout.md | 保持已验收的交互和主题。 |
| UserAvatar | 直接复用 | design.md §8.14 | 调度候选人与用户列表使用同一头像。 |
| ThemeToggle | 直接复用 | design.md §8.10 | 保持已验收的交互和主题。 |
| AdminHeader | 直接复用 | docs/pending-specs/AdminHeader.md | 保持已验收的交互和主题。 |

实际渲染的组件库：
- AdminDispatchView.vue：Icon、ElButton、ElTag
- AdminDispatchWorkersView.vue：Icon、ElButton、ElDialog、ElTag、ElPopover、ElCheckbox
- AdminDirectoryLayout.vue：Icon、ElPagination
- WorkerTasksView.vue：ElButton
- UserOrdersView.vue：Icon、ElButton、ElSkeleton、ElTag、ElOption、ElSelect、ElDatePicker、ElConfigProvider
- OrderRow.vue：Icon、ElTag
- DirectorySelect.vue：Icon、ElPopover
- BuildingTreeSelect.vue：Icon、ElPopover
- AdminDialogHeading.vue：Icon
- DispatchNotices.vue：Icon、ElButton
- UserLayout.vue：Icon、ElDropdown、ElDropdownItem、ElDropdownMenu
- AdminLayout.vue：Icon、ElButton、ElDialog、ElDrawer、ElDropdown、ElDropdownItem、ElDropdownMenu、ElTooltip
- ThemeToggle.vue：Icon
- AdminHeader.vue：Icon、ElButton、ElDialog

回归：校验名册与真实模板，并对四个视口运行交互测试。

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
