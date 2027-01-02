# 维修工考核 · UI 设计

## 维修工考核（admin-assessment）
<!-- ui-page: {"id":"admin-assessment","title":"维修工考核","role":"管理员","summary":"按月份和维修工范围查看真实工单绩效，并导出相同筛选的考核结果。","category":"列表管理","path":"repair-web/src/views/admin/AdminAssessmentView.vue","rules":[{"id":"admin-directory-layout","scope":{"kind":"file","path":"repair-web/src/views/admin/AdminAssessmentView.vue"}}]} -->

![维修工考核改版，使用模拟数据的浏览器截图](mockups/monthly-preview.png)

管理员从系统管理进入。标题和总人数位于左侧；右上角导出当前筛选的 CSV。默认上海当前月份，调整月份或输入姓名/工号即查，约 300ms 防抖，兼容中文输入法。搜索、月份变更回到第一页；切换期间取消过时请求。真实人员无样本时保留行，单量为 0、不可计算值使用“—”，不显示零星与零分。表格按工号身份和指标组织，超时率与满意度仅显示指标值，省略可判单数与评价条数。筛选栏下方直接展示绩效表。表格复用 UserAvatar，派单和完工用蓝绿条共用当前页最大单量，满意度显示星标与两位小数。加载、空态、失败可重试为不同状态。

复用 AdminDirectoryLayout 的布局/表格容器和分页、AdminEmptyState 的图标+标题、现有输入与表格、directory.css 和正式 Token。新增 UI 不引入候选 Token；图标沿用本地已注册资源。设计草图不是验收证据；实际验收记录如下。

## V25 本人实际验收（2027-01-01）

00:57:24 +08，项目负责人明确选择「三项功能及联动验收通过」。本功能范围：维修工考核统计与 CSV 导出。 该确认是整体验收，不声称每条用例逐项操作。00:58:05 +08 另确认「确认上述既有功能仍正常」，其中包括原登录/侧栏、用户管理/故障分类、报修/维修任务、派单/险情/通知、评价/低分回访、库存、操作审计、知识库/FAQ。涉及原共享源的具体继任及两条原始消息定位见 [验收记录](验收记录.json) 和[联合报告](../dashboard/测试报告.md)。
