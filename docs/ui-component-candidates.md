# 候选组件

首次新增的真实资源及第一处实际使用记录在本表；现有正式组件继续使用 `docs/ui-assets.md`。候选记录可指向页面内结构或独立组件，类别以分号分隔；规范不存在时用 —。实际代码满足第二处同职责复用后，将记录迁入正式表，不在两张表重复。当前候选为空，不登记尚未实施的构想。

| ID | 名称 | 分类 | 职责 | 源码路径 | 定位锚点 | 实际使用位置 | 规范引用 |
|---|---|---|---|---|---|---|---|
| DiagnosticErrorNotice | 错误编号提示 | 反馈 | 显示可复制的诊断编号及关闭动作，不代替原页面反馈 | `repair-web/src/components/DiagnosticErrorNotice.vue` | `DiagnosticErrorNotice` | `template:repair-web/src/App.vue` | `docs/pending-specs/DiagnosticErrorNotice.md` |
