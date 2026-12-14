# UI 工程 manifest

> 本文件是 ui-engineering-workflow 的唯一登记表：架构绑定 / 设计体系 / MCP / 产物目录 / 运行约定。各阶段从这里取事实，不读散落声明。

## 1. 架构绑定

| 键 | 值 |
|---|---|
| 项目指令文件 | `AGENTS.md`（已创建） |
| 前端框架 | Vue 3 SPA（依据 `AGENTS.md` 全局架构） |
| UI 组件库 | Element Plus（依据 `AGENTS.md` 全局架构） |
| CSS 方案 | Tailwind CSS（依据 `AGENTS.md` 全局架构） |
| CSS 配置文件 | `repair-web/tailwind.config.ts`（已创建）、`repair-web/src/styles/tokens.css`（已创建） |
| 源码范围 | `repair-web/src` |
| 资产目录 | `repair-web/src/assets` |
| 图标方案 | 外部组件库 |
| 图标库 | `@iconify/vue` |
| SVG 图标目录 | — |
| 变量忽略前缀 | `--el-`、`--tw-` |

## 2. 设计体系

| 键 | 值 |
|---|---|
| design.md | `.BearWhite/sdlc-workflow/ui/design.md`（已生成，v1.0） |
| Token 定义文件 | `repair-web/src/styles/tokens.css` |
| 判定 | 重建完成 |
| 一致性 | 一致 |

## 3. MCP

| 键 | 值 |
|---|---|
| 推荐状态 | 已推荐 |
| 已接入服务 | `github`（HTTP，用户级 `~/.zcode/cli/config.json`；PAT 已配置，`X-MCP-Toolsets=repos,issues`、`X-MCP-Readonly=true`，待重启验证） |
| 用户取舍 | 接入 GitHub；Iconify MCP 已按用户决定移除（2026-12-07） |

## 4. 产物目录

| 键 | 值 |
|---|---|
| ui-assets | `docs/ui-assets.md` |
| pending-specs | `docs/pending-specs/` |

## 5. 运行约定

| 键 | 值 |
|---|---|
| 版本控制时点 | 阶段 4 审查 PASS 后经 git-commit 提交本轮代码与运行时文件；阶段 5 确认无未审查代码后单独提交资产登记与收尾 |
| 续跑指针 | state.md 的断点与下一步（引用清单键名，不重复路径） |