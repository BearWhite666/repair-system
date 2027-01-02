# 候选组件

首次新增的真实资源及第一处实际使用记录在本表；现有正式组件继续使用 `docs/ui-assets.md`。候选记录可指向页面内结构或独立组件，类别以分号分隔；规范不存在时用 —。实际代码满足第二处同职责复用后，将记录迁入正式表，不在两张表重复。不登记尚未实施的构想。

| ID | 名称 | 分类 | 职责 | 源码路径 | 定位锚点 | 实际使用位置 | 规范引用 |
|---|---|---|---|---|---|---|---|
| RepairAssistant | 维修小助手 | 弹层; 数据录入 | 报修人端悬浮桌宠、图文诊断与草稿交接 | `repair-web/src/views/user/RepairAssistant.vue` | `RepairAssistant` | `template:repair-web/src/views/user/UserLayout.vue` | `.BearWhite/sdlc-workflow/design/assistant/UI设计.md` |
| DiagnosticErrorNotice | 错误编号提示 | 反馈 | 显示可复制的诊断编号及关闭动作，不代替原页面反馈 | `repair-web/src/components/DiagnosticErrorNotice.vue` | `DiagnosticErrorNotice` | `template:repair-web/src/App.vue` | `docs/pending-specs/DiagnosticErrorNotice.md` |
| KnowledgeTransferDialog | 知识库导入弹窗 | 弹层; 数据录入 | 知识库专用同步导入、草稿及逐行结果；复用正式导入外壳与上传区域 | `repair-web/src/views/admin/KnowledgeTransferDialog.vue` | `KnowledgeTransferDialog` | `template:repair-web/src/views/admin/AdminKnowledgeView.vue` | `.BearWhite/sdlc-workflow/design/kb/UI设计.md` |
| KnowledgeOperations | 知识库检索运行 | 数据展示; 导航 | 知识库反馈与索引同步状态、日期筛选及重试 | `repair-web/src/views/admin/KnowledgeOperations.vue` | `KnowledgeOperations` | `template:repair-web/src/views/admin/AdminKnowledgeView.vue` | `.BearWhite/sdlc-workflow/design/kb/UI设计.md` |
