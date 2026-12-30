# 调度、维修工配置与险情值班 · UI 设计

派单、值班和事件权限见[调度功能设计](../../build/archive/dispatch/功能设计.md)，通用布局与 Token 见[全局 UI 规范](../../ui/design.md)。调度主页面见[调度安排和超时策略](../sla/UI设计.md)。

## 维修工配置（admin-dispatch-workers）

<!-- ui-page: {"id":"admin-dispatch-workers","title":"维修工配置","summary":"查看维修工接单状态，单人或批量配置维修技能、服务楼栋与接单上限。","path":"repair-web/src/views/admin/AdminDispatchWorkersView.vue","category":"列表管理"} -->

### 用户任务与操作路径

管理员从「调度安排」进入「维修工配置」，核对当前接单状态，选择一人或勾选多人配置维修技能、优先负责楼栋与接单上限。账号档案与权限仍在用户管理处理。

### 信息层级与交互

目录先展示人员及状态，再展示技能、服务楼栋、接单上限和操作。配置在选中人员后打开，楼栋通过选择与移除管理；批量处理显示各项反馈。

### 复用资源与设计依据

沿用 `AdminDirectoryLayout` 及项目已有选择器。界面与候选职责见[调度页面设计](../../build/archive/dispatch/功能设计.md#31-前端-ui-增量)。

## 值班安排（admin-dispatch-duty）

<!-- ui-page: {"id":"admin-dispatch-duty","title":"值班安排","summary":"查看和新增或编辑险情值班班次，设置值班时间、主岗和备岗维修工。","path":"repair-web/src/views/admin/AdminEmergencyDutyView.vue","category":"列表管理"} -->

### 用户任务与操作路径

管理员从「调度安排」打开「值班安排」，查看全周班次与缺班时段。可新建班次，也可点已排班次修改工作日、时间和不同的主岗、备岗。跨日班次的任一分段打开同一个编辑表单。

### 信息层级与交互

周表从周一至周日展开，时间轴在左；班次卡以带文字的主岗、备岗区分人员，窄屏横滚并保留时间列。缺班时提示覆盖缺口，班次冲突保留输入并反馈，保存成功后刷新周表。

### 复用资源与设计依据

使用 `AdminPage`、`DirectorySelect`、`AdminDialogHeading` 与 Element Plus 弹窗。页面设计见[正式 UI 增量](../../build/archive/dispatch/功能设计.md#31-正式-ui-增量需重新验收)。

## 险情处理（admin-emergencies）

<!-- ui-page: {"id":"admin-emergencies","title":"险情处理","summary":"管理员查看险情分组、现场信息、关联工单及接管记录，按事件权限核查和处理。","path":"repair-web/src/views/EmergencyEntryView.vue","category":"列表与详情"} -->

### 用户任务与操作路径

有事件权限的管理员打开险情处理，从「待我核查」「其他在办险情」或「等待维修确认」定位事件，查看现场信息、关联工单与处理记录，按当前权限核查、处置或交接。

### 信息层级与交互

列表突出无人接管等待处理情形。待核查详情优先展示摘要、报修原文与已授权照片；已确认详情突出维修进度、人员与处理记录，原文可按需展开。宽屏列表和详情并置，移动端切换列表与详情。核查备注选填，确认结果更新所在分组，读取失败可重试。

### 复用资源与设计依据

正式入口使用 `ProductionEmergencyView`，沿用 `AdminPage`、统一空态及现有状态、弹窗和时间线规范。设计依据见[正式 UI 增量](../../build/archive/dispatch/功能设计.md#31-正式-ui-增量需重新验收)。

## 险情值班（duty-emergencies）

<!-- ui-page: {"id":"duty-emergencies","title":"险情值班","summary":"有值班权限的维修工查看分组险情和现场资料，按事件授权接管、核查或交接。","path":"repair-web/src/views/EmergencyEntryView.vue","category":"列表与详情"} -->

### 用户任务与操作路径

有值班权限的维修工查看本人权限范围内的险情，打开详情核对现场信息，按事件授予的操作接管、核查或交接。接管与实际维修接单是两次独立操作。

### 信息层级与交互

事件分组与详情沿用正式险情工作台。列表显示待核查、在办和等待维修确认信息，详情按当前事件权限显示可用操作、责任关系与处理记录。通知可定位关联事件，接管须由值班人明确操作。

### 复用资源与设计依据

沿用 `ProductionEmergencyView` 的现场、状态与详情控件，值班与核查边界见[正式险情接入设计](../../build/archive/dispatch/功能设计.md#第四步正式险情告警接入用户已确认p0p5增量)。
