# KnowledgeQuestionRow

复用经确认的管理端问题列表行，标题、分类/版本副文案及可选尾部状态插槽；报修端不接收管理员状态或版本。选中用项目 primary-subtle 底色和左侧主色线，未选中保留 hover，支持 focus-visible。button 原生键盘操作；管理端 aria-pressed，报修端 aria-current。select 发出真实 MouseEvent，业务由父页面处理。

本轮目标图已确认，实际页面视觉验收待用户确认。
