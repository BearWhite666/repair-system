# sdlc-workflow 状态

- 项目: 校园报修工单与调度平台
- profile: full
- 当前阶段: build
- 当前功能: 无
- 当前进度: category 已于 2026-12-18 经用户验收并完成归档，含管理员最高权限与角色直达路由修订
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
| build | in_progress | `build/archive/category/功能设计.md`、`build/archive/category/测试报告.md`、`build/archive/category/功能归档.md` | 已验收（2026-12-18） | auth、category 均已归档，等待用户选择下一功能 |

## 待定项

- 2026-12-18 用户要求删除登录成功页。HomeView 已删除，管理员默认分类后台，维修工/报修人各有入口并明确提示业务未开放。详见功能设计 §3.1.1。

- category 已完成归档。实际结果及下游联调限制见 `build/archive/category/测试报告.md`，用户复查结论见 `build/archive/category/功能归档.md`。

- auth 已归档（2026-12-17，用户验收）；归档目录 `build/archive/auth/`，`architecture/功能实现索引.md` 状态已改为「已归档」。
- `ui/design.md` §9.2 仅保留 report/worker/dashboard 三个历史页面档案：后续功能启动时迁到各自 §3.1；auth 登录/改密两页已删除并迁到 `build/archive/auth/功能设计.md` §3.1。
- auth 视觉门遗留 P2（不阻塞）：改密页退出登录入口、深色主题无用户可见切换入口（全局 UI 缺口）、深色品牌标记对比、全站输入框边框对比、登录页字段错误未建立 id/aria 关联；状态截图（loading/error/disabled）未补。
- auth 仍待补（P2）：登录失败计数仍是读-改-写 + 乐观锁，未改原子 SQL；并发失败可能少记一次。
- category 删除规则已由用户单独确认（2026-12-17）。未被引用可删除，有工单或 FAQ 引用返回 40001。用户已于本轮授权修改权限规则后实施。
- 环境：本机 MySQL/Redis 可用；Docker 未启用；E2E 使用前端 5174 → 后端 18080。
- 策略：架构设计（上下文/包/部署）+ 功能设计（流程/文件/类与算法、§3.1 前端 UI 增量，以及接口/表/测试的设计视图 §5/§6/§7）+ 接口文档/数据库表/测试计划（维护视图）+ 每个功能的测试报告与视觉审查；设计看功能设计，维护代码/测试看维护视图；不设 detail、change、概要设计、详细设计、legacy、缺陷台账。

## 断点

- 最后完成: 2026-12-18 用户确认「没问题了，归档分类管理功能并提交代码」。category 的设计、测试报告、61份既有设计与证据文件及复查结论已收录到 `build/archive/category/`。后端全量73执行通过、定向24通过、MySQL认证7+分类13通过。最终前端42条单元测试、11条E2E、静态检查及构建通过，视觉门两轮最终PASS。
- 下一步动作: 等待用户选择下一功能。report/progress/kb 的真实跨页面联调和log持久审计仍待对应功能。Chrome未发现可用安装，兼容性待补。

- 本轮路由修订已通过用户验收，证据位于 `build/archive/category/证据/路由截图/`。本次按用户指示提交分类管理及路由变更，不自动启动下一功能。
