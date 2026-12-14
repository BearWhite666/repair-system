# sdlc-workflow 状态

- 项目: 校园报修工单与调度平台
- profile: full
- 当前阶段: build
- 当前功能: auth
- 跳过阶段: 无
- 图表渲染器: plantuml skill（架构图/包图；本地 JAR 回退）
- 下一步命令: sdlc:build

## 阶段状态

| 阶段 | 状态 | 基线产物 | 审批 | 备注 |
|---|---|---|---|---|
| init | frozen | state.md / traceability.md | 已确认 | 用户选择 full |
| research | frozen | research/调研报告.md | 已确认（2026-11-30） | 三部分 + 来源台账；未决问题章节已删除 |
| requirements | frozen | requirements/需求规格.md | 已确认（2026-12-07，v1.2） | 取消维修工接单；自动派单直接 ASSIGNED，完成进入 PENDING_CONFIRM |
| architecture | frozen | architecture/架构设计.md、接口文档.md、数据库表.md、功能实现索引.md | 已确认 | 只写上下文/包/部署；接口、表、类/算法分别归接口文档、数据库表、功能设计 |
| ui | frozen | ui/design.md | 已确认（2026-12-07） | 3 个代表页已归档；设计 Token 与页面布局档案 |
| build | in_progress | build/auth/功能设计.md | 已确认（2026-12-13，用户审阅通过） | auth 实施基线已归档；U/P/I/S（含 E2E）通过；Redis token allowlist 已接入；测试报告 `build/auth/测试报告.md`；A 层 UAT 待验收；功能归档待补 |

## 待定项

- auth A 层 UAT 待用户验收（TC-global-A-01/A-02，步骤见 `build/auth/测试报告.md` §4）。
- auth 功能归档待 A 层通过后补写；`architecture/功能实现索引.md` 中 auth 状态为「进行中」。
- 后续功能从 category 开始；每完成一个功能，更新 `tests/测试计划.md`、`architecture/接口文档.md`、`architecture/数据库表.md` 与 `architecture/功能实现索引.md`。
- 环境：本机 MySQL/Redis 可用；Docker 未启用；E2E 使用前端 5174 → 后端 18080。
- 策略：架构设计（上下文/包/部署）+ 功能设计（流程/文件/类与算法，以及接口/表/测试的设计视图 §5/§6/§7）+ 接口文档/数据库表/测试计划（维护视图，与功能设计 §5/§6/§7 同源）+ 每个功能的测试报告；设计看功能设计，维护代码/测试看维护视图；不设 detail、change、概要设计、详细设计、legacy、缺陷台账。

## 断点

- 最后完成: auth U/P/I/S（含 E2E）通过；2026-12-14 策略重构（删除 detail/change/概要/详细设计/legacy/缺陷台账；接口进 architecture/接口文档.md、表进 architecture/数据库表.md、测试计划归 tests、测试报告按功能归档）。
- 下一步动作: 用户 A 层验收 TC-global-A-01/A-02；通过后写 `build/archive/auth/功能归档.md` 并把功能实现索引 auth 状态改为「已归档」，再用 category 跑下一个功能。