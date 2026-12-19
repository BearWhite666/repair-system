# 项目指令文件架构绑定模板

将以下段落写入宿主识别的项目指令文件（`AGENTS.md` / `CLAUDE.md` 等），方括号内容按实际项目填写。sdlc-workflow 的 UI 与 Build 阶段从这里读取技术栈、组件库、图标方案与设计规范路径，不另建 manifest。

```md
## 全局架构

- 当前项目使用的前端框架为：[如 React 18 / Vue 3 / Next.js 14]
- 当前项目使用的 UI 组件库为：[如 Hero UI / Shadcn UI / Element Plus / 无]
- 当前项目的图标方案为：[外部组件库 | 自建 SVG]
- 图标方案明细为：[外部组件库模式填库名，如 lucide-react；自建 SVG 模式填图标目录，如 src/components/icons]
- 当前项目使用的 CSS 方案为：[如 Tailwind CSS / UnoCSS / SCSS Modules]
- 本项目的设计规范资产位于：`.BearWhite/sdlc-workflow/ui/design.md`
- 本项目的 Token 定义文件位于：[如 src/styles/tokens.css、tailwind.config.ts]
- 本项目的 UI 决策记录位于：`.BearWhite/sdlc-workflow/ui/UI-UX-Pro-Max决策记录.md`
- 每次前端 UI 验收必填 `UI验收.md` 的「组件验收」和 `UI验收.json` 的 `reuse`，涵盖真实使用、复用理由、库控件、待收录规范和回归结果。同步 `docs/ui-assets.md`，未收录的复用组件在 `docs/pending-specs/<组件名>.md` 登记尺寸规格、状态颜色、交互反馈。失败和独立复验同样适用。
- 图标只能来自上述图标方案；严禁使用 Emoji 作为图标，严禁自行切换图标方案
- UI 代码必须同时遵守 UI 底线规范与本项目 `design.md` 的 Token 体系
- 页面级布局以下列文件的功能设计 §3.1 为准：[build/<feature>/功能设计.md]
```

## 填写说明

1. 前端框架、组件库、CSS 方案、路径必须与 `package.json`、锁文件与实际配置核对后填写，不得臆测。
2. 组件库与图标方案由用户确认；AI 只给 2–3 个候选与取舍，不替用户决定、不自行切换。用户暂时不选时停止 UI 阶段，不带候选继续。
3. 最后四行为固定约束句，必须保留。
4. 项目尚无 `design.md` 时仍先声明路径，由 `sdlc:ui` 阶段 1 生成；不得把设计规范写到其他文件后留空声明。
5. 本项目使用 `ui-ux-pro-max` 作为参考源，所有 UI 相关环节必查；决策统一追加到上述决策记录文件，不在本文件重复。
