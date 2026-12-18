# sdlc-workflow 状态

- 项目: 校园报修工单与调度平台
- profile: full
- 当前阶段: build
- 当前功能: users
- 当前子阶段: B4
- UI 证据协议: 2
- 当前进度: auth、category、users 使用现行 v2 验证；组件登记双向核对 60 条关系。users 位于 B4 正式功能测试，未进入 B5 或 B6。
- 跳过阶段: 无
- 图表渲染器: plantuml skill（本地 JAR）
- 下一步命令: sdlc:build

## 阶段状态

| 阶段 | 状态 | 基线产物 | 审批 | 备注 |
|---|---|---|---|---|
| init | frozen | state.md / traceability.md | 已确认 full | 使用项目内 .agents/skills/sdlc-workflow |
| research | frozen | research/调研报告.md | 2026-11-30 原基线确认 | 新增开源/架构资料为迁移补充，不改变既有业务取舍 |
| requirements | frozen | requirements/需求规格.md | 2026-12-07 原基线确认，users 后续修订见正文 | 19 个功能，源图/SVG/PNG 各 57 |
| architecture | frozen | architecture/架构设计.md、接口文档.md、数据库表.md、功能实现索引.md | 原基线确认 | 设计视图与维护视图同次同步 |
| ui | frozen | ui/design.md、ui/UI-UX-Pro-Max决策记录.md | 2026-12-07 原基线确认 | 页面布局只写功能设计 §3.1 |
| build | in_progress | build/users/功能设计.md | B1 已确认，B5 未确认 | B3 现行证据 PASS；留在 B4，不归档、不自动提交 |

## 待定项

- 历史定向复测的用户接受记录保留在 Git；它不代表 B5 业务验收。
- 控件边框复测与三档浏览器交互证据已记录；不据此宣称完整无障碍达标。
- 本机定向视觉验证使用 Edge；真实环境和生产吞吐另按正式功能测试验收。

## 断点

- 最后完成: 当前 v2 验证、三档默认截图、测试证据及组件登记双向验收已核对；旧中间产物不再保留在工作树。
- 下一步动作: 执行 users B4 正式功能测试，核实 API、编号、导入和首次登录；后续 B5 用户业务验收及 B6 归档另行处理。
