# 数据看板 · UI 设计

## 工作台（admin-dashboard）

<!-- ui-page: {"id":"admin-dashboard","title":"工作台","role":"管理员","summary":"按日期、分类、楼栋和维修工查看工单数量、趋势、真实评价与绩效，并导出当前筛选工单。","category":"工作台","path":"repair-web/src/views/admin/AdminDashboardView.vue"} -->

管理员在已有侧栏工作空间点击“工作台”。AdminPage 容器显示标题和导出；日期及三个可搜索的 DirectorySelect 选择后立即生效，不设查询按钮。首页优先显示工单总数、当前状态、效率与评价，再看分类、星级和新增趋势。维修工绩效按需单独加载并显示分页；未加载与真零严格区分。主数据失败清除旧数值并允许重试。无工单显示 AdminEmptyState 图标+标题；无均值用“—”，导出保持当前筛选，不下载其它工单。统计标题和数值清楚区分，状态信息不过度铺陈，不使用外部图表资源。设计稿非验收截图：

![数据看板目标布局](mockups/dashboard.svg)

正式验收待用户在可访问环境核对。
