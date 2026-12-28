# UI 结构化证据 v2

本协议用于存在实际产品 UI 影响的功能或维护。仅工程变更将比较的运行输入、影响判定和门禁验证写入功能设计及测试报告。保留历史正文、JSON、截图、哈希与用户确认的原始范围；工程合同、影响选择与反例报告单独存证。

保存到 `build/<feature>/证据/UI验收.json`；同目录 Markdown 记录基准差异、AI 调整、用户反馈及遗留。所有证据引用均为项目内普通文件路径，使用 / 分隔。

| 字段 | 要求 |
|---|---|
| version / feature / status | 2；当前功能 slug；PASS、FAIL 或 ACCEPTED。 |
| sources | 页面合同、组件、Token、路由等实际影响文件的 path 和 sha256；不得加入 .github/workflows/** 或 .agents/skills/sdlc-workflow/scripts/ui-check.mjs。 |
| design | mode 为 baseline（沿用已确认的样板）或 design-change（新的关键设计）；baseline 为基准图／规范文件数组，evidence 为对照稿与差异记录数组；design-change 额外要求 approval，引用人确认。 |
| automation | 恰好三条 kind：style、unit、browser，各有实际 command、passed、evidence；同类多条命令可在一份运行证据里列明。 |
| reuse | 组件验收必填，含 `passed`、`evidence`、`components`、`libraryUsage`，字段与范围见下文。 |
| pages | 每页 route、source、reference、consistency、states、viewports、stateEvidence、shots。reference 与 consistency 保留 reason／passed 和 evidence。 |
| issues / acceptance | 保留 P0／P1／P2 问题记录；fixed 附 fixEvidence，accepted 附 acceptance。ACCEPTED 的顶级 acceptance 记录用户确认，不能由自动化代填。 |

- states 必含 default 和合同适用状态；非 default 可用 stateEvidence 的同名键引用测试记录或截图。viewports 从 1440、768、390 选择，关键设计全选；沿用样板而少于三档时填 viewportReason。每个声明视口必须有唯一一张 default PNG，附 route 对应的 state、width、path、sha256。追加的状态截图也校验文件与哈希。
- UI 证据与 CI 完整性分开核验：UI sources 必须覆盖真实 UI 输入，禁止将 .github/workflows/** 整份工作流或 .agents/skills/sdlc-workflow/scripts/ui-check.mjs 检查器实现本身作为 UI 源文件。检查器由自身回归测试覆盖，自身代码调整不应造成所有页面指纹失效。独立 CI 检查应解析实际配置，核对受保护任务实际执行的命令、工作目录、必要条件及失败传播，不能只搜索文本；新增无关后端任务不必刷新 UI 截图。旧证据迁移仅删除错误纳入的工作流与上述检查器实现 source 项，保持其余 UI 源、截图及已记录验收结论不变；如真实 UI 输入变更仍须重新复测，不得凭迁移豁免。CI 完整性由项目适配器、必需检查与分支保护共同维护；不得因 CI 配置不在 sources 中忽略 CI 门禁。
- 工作区门禁只读取 v2。旧验收结论保存在 Git 历史，不重打分、不把旧格式作为现行依据。历史链接可以作为追溯说明，但不替代当前文件证据。
- `sdlc-check.mjs --root <项目根> --ui-only` 核验当前证据，`--strict-ui` 同时执行完整项目门禁。检查器只验证文件、结构与已记录结果，不会执行应用或判断审美。旧证据、基准或代码发生变化时按实际复测，不得只刷新哈希。

## 历史证据来源分类

本项目的 `ui/历史证据来源分类.json` 锚定已经验收的 Git 树。只对其中登记且与历史 Git 报告字节一致的旧归档，将测试工具从视觉源码失效判定中独立出来。原始来源哈希由 Git blob 重新核验，旧截图、用户意见、验收正文和数值不更新。npm 混合清单只有明确列出的测试命令可变，依赖、构建命令和其他字段变化仍然阻断。未来实际 UI 复验生成新证据，不沿用迁移豁免；测试入口由 CI 合同、收集清单与执行报告独立验证。

## 组件验收

每次出具报告都使用 [UI 验收模板](../../assets/templates/UI验收.md) 的 `## 组件验收`。正文明确使用位置、复用方式与原因、库控件、待收录去向和受影响页面回归结果。即使无新增，也要区分沿用、补登记和无需建档的原因。独立维护、失败和归档复验均按同一标准。

- `reuse.passed` 表示组件检查结果，`reuse.evidence` 引用真实使用核对记录。与页面整体结论分开，不能用截图替代源码核验。若未通过，保留失败证据并阻断放行。
- `components[]` 每个项目组件一项。填写 `name`、实现 `path`、`action`、`reason`、`consumers`、`spec`、`evidence`。处理方式选直接复用、扩展复用、抽离复用、新增组件或页面专属。证据覆盖引用与受影响页面回归，正文说明通过、失败或未测范围。没有项目组件时记 `[]` 并说明原因。
- `consumers` 为实际使用方数组。模板填项目相对文件路径，父布局和独立路由入口填完整受审路由。沿页面向内核对，不能漏写共享布局的子组件。一个组件兼作独立页与内嵌视图时两个入口均写。
- `spec` 与 [实现清单](asset-sop.md) 的规范审查列一致。候选填 `docs/pending-specs/<组件名>.md`，已收录填 `design.md §8.具体编号`，如 `design.md §8.2`。页面专属可填 `页面专属`，写明业务耦合原因。将相关实现、消费文件、规范和登记表纳入 `sources`。候选收录时一并迁移引用，不能留下已删除文件的快照。
- `libraryUsage` 为按直接使用文件分组的对象，值是去重的 `库名:组件名` 数组，如 `{"src/Panel.vue":["example-ui:Button"]}`。无库控件记 `{}` 并说明原因。无项目组件也无库控件时，两项都保留，并在正文写明「无项目组件」「无库控件」和核验依据。
- 通用检查器验证报告、登记、引用及文件。实际渲染由项目适配器双向核对，缺适配器时逐项人工检查并留证。按模板填好两份报告后执行项目核验及 `sdlc-check.mjs --root <项目根> --ui-only`。不得跳过失败项。
