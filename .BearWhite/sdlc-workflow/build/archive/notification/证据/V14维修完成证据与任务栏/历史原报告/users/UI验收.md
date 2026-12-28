# 用户管理 UI 验收

**现行状态：P1 共享通知改动后的历史技术复验 PASS。** 本文旧日期、用户原确认和验收结论均仅为历史记录；不代表用户已接受本轮版本。

**本轮视觉验收已通过（ACCEPTED）。** 2026-12-19，用户针对 PR #9 的[新建用户弹窗](视觉截图/gate-refresh-20261219-final/admin-users-create-1440.png)与[独立导入页](视觉截图/gate-refresh-20261219-final/admin-users-import-default-1440.png)两张 1440px 截图明确回复“确认”。本次确认仅覆盖这两项布局，历史验收范围保持不变。

上一轮技术复验 **PASS**（历史记录）。用户列表、独立导入与分类页标题对齐。移动端筛选换行，列表内部滚动，导入记录和中断状态可访问。

1440、768、390px 下原问题对应状态的最低边界对比度为 /admin/users 4.07∶1，均达到 3∶1。修复前的测量保留在 [结构化记录](UI验收.json) 的 issues 中。默认输入边框使用明暗主题令牌，成功态使用成功前景色。

[Edge 交互与测量](ui-recheck-browser.json)共 84 张截图，未发现页面横向溢出或未解析的描述引用。采用本地模拟接口，未扩展历史用户验收或 B5 范围。

[基准组件对照](../基准组件对照.md)


## 组件验收

真实 AST 模板和路由引用（229关系、34库控件），按P2共享组件变化更新。旧用户接受仅原版范围，旧V12无聊天能力保持入口隐藏；新候选仍待收录。真实隔离浏览器回归结果 PASS，技术通过不代签。

| 组件 | 实际使用方 | 处理方式 | 规范 / 待收录 | 理由 |
|---|---|---|---|---|
| UserImportDialog | repair-web/src/views/admin/UserAdminView.vue；repair-web/src/views/admin/UserImportView.vue | 抽离复用 | docs/pending-specs/UserImportDialog.md | 用户列表与独立页共用完整上传弹窗。 |
| UserAvatar | repair-web/src/views/admin/UserAdminView.vue；repair-web/src/views/admin/AdminLayout.vue | 直接复用 | design.md §8.14 | 账号、用户列表和确认弹窗通过稳定身份标识保持头像一致。 |
| DirectorySelect | repair-web/src/views/admin/UserAdminView.vue；repair-web/src/components/AdminDirectoryLayout.vue | 直接复用 | design.md §8.2 | 组织、状态、每页条数和表单选择共用弹层及键盘交互。 |
| BuildingTreeSelect | repair-web/src/views/admin/UserAdminView.vue | 抽离复用 | docs/pending-specs/BuildingTreeSelect.md | 用户编辑与新建使用相同楼栋目录、搜索和叶节点逻辑。 |
| AdminDialogHeading | repair-web/src/views/admin/UserAdminView.vue；repair-web/src/views/admin/UserImportDialog.vue；repair-web/src/views/admin/AdminLayout.vue；repair-web/src/components/AdminHeader.vue；repair-web/src/components/NotificationCenter.vue | 直接复用 | design.md §8.8 | 账号、用户管理与共享上传弹窗沿用同一标题组件。 |
| AdminDirectoryLayout | repair-web/src/views/admin/UserAdminView.vue | 抽离复用 | docs/pending-specs/AdminDirectoryLayout.md | 共用真实目录布局、选择工具栏和分页。 |
| AdminLayout | /admin/users；/admin/users/import | 直接复用 | docs/pending-specs/AdminLayout.md | 管理端与已授权维修工工作区共用实际AdminLayout父壳、侧栏、移动抽屉、主题、个人资料与退出，不复制外壳。 |
| UserImportTaskResult | repair-web/src/views/admin/UserImportView.vue；repair-web/src/views/admin/UserImportForm.vue | 抽离复用 | docs/pending-specs/UserImportTaskResult.md | 上传结果与历史明细共用查询、轮询、分页和失败筛选。 |
| AdminPage | repair-web/src/views/admin/UserImportView.vue；repair-web/src/components/AdminDirectoryLayout.vue | 抽离复用 | docs/pending-specs/AdminPage.md | 统一独立页面边界，嵌入时省略页面壳。 |
| UserImportForm | repair-web/src/views/admin/UserImportDialog.vue | 抽离复用 | docs/pending-specs/UserImportForm.md | 同一上传弹窗负责 CSV 初检与提交。 |
| AdminHeader | repair-web/src/views/admin/AdminLayout.vue | 抽离复用 | docs/pending-specs/AdminHeader.md | 实际共享同一顶栏和通知入口；按当前工作区上下文显示帮助/身份，不扩大角色权限。 |
| ThemeToggle | repair-web/src/components/AdminHeader.vue | 直接复用 | design.md §8.10 | 由共享顶栏统一切换并记住明暗主题。 |
| NotificationCenter | repair-web/src/components/AdminHeader.vue | 直接复用 | docs/pending-specs/NotificationCenter.md | 从真实AdminHeader或UserLayout承载唯一通知模态，worker context不访问管理导入，保留代际标读和旧能力兼容。 |
| NoticeList | repair-web/src/components/NotificationCenter.vue | 直接复用 | docs/pending-specs/NoticeList.md | 三端 NotificationCenter 统一承载紧凑通知列表，保留同一阅读与角色跳转语义。 |
| AdminEmptyState | repair-web/src/components/NoticeList.vue | 直接复用 | docs/pending-specs/AdminEmptyState.md | 无通知时嵌套复用共享空态。 |

### 实际组件库控件

| 页面 | 实际解析的库控件 |
|---|---|
| repair-web/src/views/admin/UserAdminView.vue | @iconify/vue:Icon；element-plus:ElAlert；element-plus:ElButton；element-plus:ElCheckbox；element-plus:ElDialog；element-plus:ElInput |
| repair-web/src/views/admin/UserImportView.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElDrawer；element-plus:ElPagination |
| repair-web/src/views/admin/UserImportDialog.vue | element-plus:ElDialog |
| repair-web/src/components/DirectorySelect.vue | @iconify/vue:Icon；element-plus:ElPopover |
| repair-web/src/components/BuildingTreeSelect.vue | @iconify/vue:Icon；element-plus:ElPopover |
| repair-web/src/components/AdminDialogHeading.vue | @iconify/vue:Icon |
| repair-web/src/components/AdminDirectoryLayout.vue | @iconify/vue:Icon；element-plus:ElPagination |
| repair-web/src/views/admin/AdminLayout.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElDialog；element-plus:ElDrawer；element-plus:ElDropdown；element-plus:ElDropdownItem；element-plus:ElDropdownMenu；element-plus:ElTooltip |
| repair-web/src/views/admin/UserImportTaskResult.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElCheckbox；element-plus:ElPagination；element-plus:ElProgress |
| repair-web/src/views/admin/UserImportForm.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElCard |
| repair-web/src/components/AdminHeader.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElDialog |
| repair-web/src/components/ThemeToggle.vue | @iconify/vue:Icon |
| repair-web/src/components/NotificationCenter.vue | @iconify/vue:Icon；element-plus:ElButton；element-plus:ElDialog |
| repair-web/src/components/NoticeList.vue | @iconify/vue:Icon；element-plus:ElButton |
| repair-web/src/components/AdminEmptyState.vue | @iconify/vue:Icon |

[逐组件实际引用及证据核对](P2工单沟通历史兼容复验.json)。

## 独立导入页改版

- 记录优先，右侧抽屉显示任务进度与结果；关闭回到原位置。移动端用记录卡片，上传弹窗不重做。
- [本轮浏览器证据](import-history-redesign-final-20261219-browser.json)与[检查摘要](../../../../evidence/ui/import-history-redesign-final-20261219.json)。

## 新建用户宽屏三列

- 桌面 640px、平板两列、手机一列。正常桌面权限角色和保存可见；极窄及短窗口只滚动字段。编辑和批量导入不变。
- [本轮浏览器与检查摘要](../../../../evidence/ui/create-user-wide-20261219.json)。

## progress 共享入口复核
仅工单子路由、用户布局、回执和资产登记有增量。保留原验收范围和截图。已检查角色守卫单测、用户端四档页面、管理分类入口和用户管理布局回归。未重跑真实登录写操作。


## 自动派单路由影响复测

保留原视觉验收；新增路由与共享侧栏变更后的 [三档入口复测](../../dispatch/证据/路由复测.json) 和 [自动化记录](../../dispatch/证据/验证记录.json)。未扩大原功能范围。

共享布局回归：[真实 Vue 双入口对照](共享目录布局复测.json)。保留此前视觉验收记录；工单预览不是正式工单业务。


## 2026-12-26 Python 非 UI 变更回归

仅续验 .github/workflows/ci.yml 的非 UI 指纹。当前前端样式、单测、构建、Token 和复用检查通过；mock 浏览器 93 张新截图，代表截图同源对照见 .BearWhite/sdlc-workflow/build/archive/dispatch/证据/Python工程质量/ui-recheck.json。原用户确认、历史页面及组件验收结论保留，无新的用户视觉确认，本次未改 UI 源码或访问真实后台。

## 2026-12-27 P0 历史门禁快照

用户列表和独立导入三档，加上实际 Playwright 19 项：批量、列宽、院系与楼栋树、导入记录跳转及状态、焦点、移动布局。抽看 390px 目录，筛选和动作换行，分组标签可横向滚动。 当前机器复验状态为 **PASS**；历史用户确认及其截图保留原范围，不代表用户已验收当前快照。 三档 1440/768/390，共 101 张纳入结构化快照。使用隔离模拟响应，未连接业务数据库。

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
