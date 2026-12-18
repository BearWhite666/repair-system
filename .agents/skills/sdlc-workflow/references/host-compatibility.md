# 宿主兼容

## 共同标准

本 skill 使用 Agent Skills 目录格式：

```text
sdlc-workflow/
├── SKILL.md
├── commands/
├── references/
├── assets/
└── scripts/
```

`SKILL.md` 的 frontmatter 提供 `name` 与 `description`；宿主据此发现技能并决定显式或隐式调用。`commands/`、`references/`、`assets/`、`scripts/` 都是普通文件，不含宿主专有语法。

## Codex

- 全局技能目录：`~/.agents/skills/`。
- 项目技能目录：`.agents/skills/`。
- 调用：用 `/skills` 选择 `sdlc-workflow`，或显式输入 `$sdlc-workflow`，再输入阶段命令，例如 `sdlc:init`。
- Codex 已弃用自定义 prompts；不要使用 `~/.codex/prompts/` 或 `/prompts:`。可复用工作流统一用 skills。
- 参考：`https://learn.chatgpt.com/docs/custom-prompts`、`https://learn.chatgpt.com/docs/customization/overview`。

## ZCode

- 全局技能目录：`~/.agents/skills/`（本机已验证 ZCode 读取该目录）。
- 项目级：按 ZCode 当前版本的 skill 目录约定放置整个 `sdlc-workflow/`；不要把阶段文件拆散。
- 调用：从 skill 选择器选中 `sdlc-workflow`，再输入阶段命令，例如 `sdlc:init`。
- ZCode 插件格式不是本 skill 的交付前提；如另做插件包，只做薄包装，不改 `SKILL.md` 与 `commands/`。

## Claude Code

- 常见全局目录：`~/.claude/skills/`；项目目录：`.claude/skills/`。
- 调用：按 Claude Code 当前版本的 skill 调用方式选中 `sdlc-workflow`，再输入阶段命令。
- 以宿主文档为准；不要在本 skill 内写死路径。

## CodeBuddy

- 常见项目目录：`.codebuddy/skills/`。
- 调用：按 CodeBuddy 当前版本的 skill 选择方式选中 `sdlc-workflow`，再输入阶段命令。
- 以宿主文档为准；不要在本 skill 内写死路径。

## 只有 AGENTS.md 的宿主

若宿主只支持项目指令文件、不支持 Agent Skills 发现：

1. 把整个 `sdlc-workflow/` 目录放进项目可读位置，例如 `tools/sdlc-workflow/`。
2. 在 `AGENTS.md` 增加一段路由说明：

```markdown
## 软件工程流程

需要走调研、需求、架构设计、UI、按功能编码与测试时，先读 `tools/sdlc-workflow/SKILL.md`，再按其中命令表读取对应 `commands/sdlc-*.md`。阶段命令使用 `sdlc:init`、`sdlc:research` 等。
```

3. 这不是降级：宿主没有 skill 发现机制，用指令文件路由同一套协议；核心文件不变。

## 原生斜杠命令适配

宿主支持 Markdown 命令目录时，可把 `commands/sdlc-*.md` 复制到其命令目录，作为薄入口：

- 命令文件保留原内容与 frontmatter，不写宿主专有语法。
- 共享资源仍以已安装的 `sdlc-workflow/` skill 目录为准；命令文件中的相对引用按 skill 目录解析。
- 若宿主命令目录与 skill 目录分离，先确认 agent 能读取已安装的 skill；不能读取就停止，不让命令文件独自运行。
- 适配层不复制 `references/`、`assets/`、`scripts/`；它们只保留一份，避免漂移。

## 能力要求

| 能力 | 用途 | 缺失时 |
|---|---|---|
| 文件读写 | 读写 `.BearWhite/sdlc-workflow/` | 停止并报告 |
| 命令执行 | 运行测试、检查器、构建 | 停止并报告 |
| Node.js ≥ 18 | 运行 `scripts/sdlc-check.mjs` 与截图脚本 | 停止并给安装指引；不用人工目检替代 |
| SVG 渲染或截图 | 需求三视图与 UI 视觉门 | 停止或明确报告「未做渲染/截图检查」；不宣称已检查 |
| 浏览器截图执行器 | Build 视觉门三档截图 | 按 `references/ui-engineering/visual-review.md` 换执行器；全部不可用则停止 |
| 第二意见 | 可选，不是宿主硬依赖 | 仅在用户要求时安排 |
| `ui-ux-pro-max` skill | UI 阶段与 Build 的必查参考 | 推荐用户安装；用户不装或 Python 不可用时按 `references/ui-engineering/pro-max.md` 记录降级，不静默跳过 |
| 网络检索（可选） | 竞品、开源项目与架构调研 | 改用用户材料；没有材料就标未验证假设，不编造 |

## 工具降级记录

所有外部能力缺失都必须在对话与 `state.md`（或当前功能证据）中记录「缺什么、怎么处理、谁确认」，并遵循与 Pro Max 同构的原则：先推荐安装，用户拒绝后降级为明确标注的替代做法，不把替代结果写成原能力结论。降级细节：

- Pro Max：`references/ui-engineering/pro-max.md`。
- 截图和设计对照：`references/ui-engineering/visual-review.md`。
- 图表渲染器：`references/diagram-renderers.md`。

## 兼容性验证清单

- 同一份 `sdlc-workflow/` 目录在 Codex 与 ZCode 中都能被发现。
- 两个宿主都能识别 `sdlc:init` 并创建 `state.md`、`traceability.md`。
- 两个宿主都能运行 `node scripts/sdlc-check.mjs --root <项目根>`。
- 核心目录内没有 `.zcode-plugin/`、`.codex/` 或其他宿主专用文件。
- `SKILL.md`、`commands/`、`references/` 中没有宿主专有语法或写死路径。
- 换宿主后，`.BearWhite/sdlc-workflow/` 的产物与追踪链保持不变。

## 已知差异

- Codex 已弃用自定义 prompts；ZCode 仍可用 skill 选择器。两者都以 `SKILL.md` 为入口，阶段命令相同。
- 各宿主的隐式触发阈值不同；不确定时用显式 skill 调用，再输入阶段命令。
- 各宿主的截图与浏览器能力不同；需求 SVG 审图与 UI 视觉验证按可用执行器执行，不可用就停止或如实报告。
