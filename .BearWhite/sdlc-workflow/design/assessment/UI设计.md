# 维修工考核 · UI 设计

## 维修工考核（admin-assessment）
<!-- ui-page: {"id":"admin-assessment","title":"维修工考核","role":"管理员","summary":"按月份和维修工范围查看真实工单绩效、样本数与统计口径，并导出相同筛选的考核结果。","category":"列表管理","path":"repair-web/src/views/admin/AdminAssessmentView.vue","rules":[{"id":"admin-directory-layout","scope":{"kind":"file","path":"repair-web/src/views/admin/AdminAssessmentView.vue"}}]} -->

![开发前布局草图，不是运行截图](mockups/monthly.svg)

管理员从系统管理进入。标题和总人数位于左侧；右上角导出当前筛选的 CSV。默认上海当前月份，调整月份或输入姓名/工号即查，约 300ms 防抖，兼容中文输入法。搜索、月份变更回到第一页；切换期间取消过时请求。真实人员无样本时保留行，单量为 0、不可计算值使用“—”，不显示零星与零分。表格按工号身份和指标组织，评价列同时说明评价数。统计口径可按需展开，避免满屏说明。加载、空态、失败可重试为不同状态。

复用 AdminDirectoryLayout 的布局/表格容器和分页、AdminEmptyState 的图标+标题、现有输入与表格、directory.css 和正式 Token。新增 UI 不引入候选 Token；图标沿用本地已注册资源。视觉和用户验收状态：待验收，不把草图当作通过证据。
