# sdlc-workflow 状态

- 项目: 校园报修工单与调度平台
- profile: full
- 当前阶段: build
- 当前功能: 无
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
| ui | frozen | ui/design.md、ui/UI-UX-Pro-Max决策记录.md | 已确认（2026-12-07） | 设计 Token、组件规范与 §9.1 全局布局；§9.2 页面布局档案为旧格式，后续按功能迁到功能设计 §3.1；Pro Max 决策改为追加记录 |
| build | in_progress | build/archive/auth/功能设计.md | 已确认（2026-12-13，用户审阅通过） | auth 已归档（2026-12-17，用户验收）；U/P/I/S（含 E2E）与视觉门通过；Redis token allowlist 已接入；改密并发 0 行→40901 已补（TC-auth-U-06）；下一功能 category 未开始 |

## 待定项

- auth 已归档（2026-12-17，用户验收）；归档目录 `build/archive/auth/`，`architecture/功能实现索引.md` 状态已改为「已归档」。
- `ui/design.md` §9.2 仅保留 report/worker/dashboard 三个历史页面档案：后续功能启动时迁到各自 §3.1；auth 登录/改密两页已删除并迁到 `build/archive/auth/功能设计.md` §3.1。
- auth 视觉门遗留 P2（不阻塞）：改密页退出登录入口、深色主题无用户可见切换入口（全局 UI 缺口）、深色品牌标记对比、全站输入框边框对比、登录页字段错误未建立 id/aria 关联；状态截图（loading/error/disabled）未补。
- auth 仍待补（P2）：登录失败计数仍是读-改-写 + 乐观锁，未改原子 SQL；并发失败可能少记一次。
- 后续功能从 category 开始；每完成一个功能，更新 `tests/测试计划.md`、`architecture/接口文档.md`、`architecture/数据库表.md` 与 `architecture/功能实现索引.md`。
- 环境：本机 MySQL/Redis 可用；Docker 未启用；E2E 使用前端 5174 → 后端 18080。
- 策略：架构设计（上下文/包/部署）+ 功能设计（流程/文件/类与算法、§3.1 前端 UI 增量，以及接口/表/测试的设计视图 §5/§6/§7）+ 接口文档/数据库表/测试计划（维护视图）+ 每个功能的测试报告与视觉审查；设计看功能设计，维护代码/测试看维护视图；不设 detail、change、概要设计、详细设计、legacy、缺陷台账。

## 断点

- 最后完成: 2026-12-17 auth 已验收并归档（E2E 4/4、后端 64 测试 0 失败、MySQL 集成 7/7、视觉门 PASS）；策略重构与改密并发冲突 40901 同次完成。
- 下一步动作: 用 category 跑下一个功能（`sdlc:build`）；启动前读 `requirements/需求规格.md` 与 `architecture/功能实现索引.md`。