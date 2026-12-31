# 库存与工单领用 · UI 设计

业务规则见[详细设计](详细设计.md)，通用布局、交互与 Token 见[全局 UI 规范](../../ui/design.md)。

## 库存管理（admin-inventory）

<!-- ui-page: {"id":"admin-inventory","title":"库存管理","role":"管理员（具备库存管理权限）","summary":"查询备件库存、登记出入库与盘点，查看库存流水。","category":"列表管理","path":"repair-web/src/views/admin/AdminInventoryView.vue","rules":[{"id":"admin-directory-layout","scope":{"kind":"file","path":"repair-web/src/views/admin/AdminInventoryView.vue"}}]} -->

### 用户任务与操作路径

具备库存管理权限的管理员从管理端打开库存管理，按名称或编码查找物品，也可切到低库存查看需补充的规格。新建条目后登记入库，出库和盘点更正分别记录；点击物品名称或行内「查看流水」打开该物品的流水。

### 信息层级与交互

列表显示物品、规格、单位、现存和预警阈值。流水按物品查看时间、类型、变化、结余、操作人、关联工单和原因。编辑资料时余额只通过流水更新，有历史的条目保留。区分暂无备件、未找到匹配项与暂无低库存备件，并在读取失败时提供重试。

### 复用资源

目录外壳、工具栏与列表分页直接复用 `AdminDirectoryLayout`（规则 `admin-directory-layout`）。物品流水抽屉的分页由本页独立控制。复用管理端导航，表单和流水沿用 `AdminDialogHeading`、`AdminEmptyState` 和 Element Plus 的现有表单与抽屉。

## 我的任务（worker-tasks）

<!-- ui-page: {"id":"worker-tasks","title":"我的任务","role":"维修工","summary":"查看和办理维修任务，完成维修时可填写实际备件领用。","category":"列表与详情","path":"repair-web/src/views/worker/WorkerTasksView.vue"} -->

### 用户任务与操作路径

沿用任务列表和「完成维修」入口。原弹窗增加折叠的「领用备件（选填）」。不展开也能完工；展开后从启用物品中按名称或规格搜索、选数量、删除行。可见当前参考余量，提交中禁连点。

### 交互与状态

弹窗选料失败时保留说明、图片、险情选择和用料草稿。无材料用户可继续原流程；选过材料后不得因加载失败而悄悄删单提交。不足时点明哪个规格、需要多少、当前可用多少，允许修改数量再提交。冲突时遵循原工单刷新流程，不自动重试带写操作；切换工单或新一轮维修时清空旧草稿。

### 复用资源与关联详情

在原弹窗内使用 `InventoryMaterialPicker`。有领用才在 `TicketTimeline` 的当轮完工记录下展示物品名称、规格、单位和实领数量，例如「灯管 · T8 × 2 支」。管理员及有权查看该工单的当事人沿用原详情入口；报修人只见本单维修用料。详情和历史均保持只读。
