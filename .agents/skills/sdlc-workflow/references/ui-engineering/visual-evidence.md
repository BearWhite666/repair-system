# UI 结构化证据 v2

保存到 `build/<feature>/证据/视觉审查.json`；同目录 Markdown 记录基准差异、AI 调整、用户反馈及遗留。所有证据引用均为项目内普通文件路径，使用 / 分隔。

| 字段 | 要求 |
|---|---|
| version / feature / status | 2；当前功能 slug；PASS、FAIL 或 ACCEPTED。 |
| sources | 页面合同、组件、Token、路由等实际影响文件的 path 和 sha256。 |
| design | mode 为 baseline（沿用已确认的样板）或 design-change（新的关键设计）；baseline 为基准图／规范文件数组，evidence 为对照稿与差异记录数组；design-change 额外要求 approval，引用人确认。 |
| automation | 恰好三条 kind：style、unit、browser，各有实际 command、passed、evidence；同类多条命令可在一份运行证据里列明。 |
| reuse | 保留 passed、evidence、components，按组件资产协议核对真实引用。 |
| pages | 每页 route、source、reference、consistency、states、viewports、stateEvidence、shots。reference 与 consistency 保留 reason／passed 和 evidence。 |
| issues / acceptance | 保留 P0／P1／P2 问题记录；fixed 附 fixEvidence，accepted 附 acceptance。ACCEPTED 的顶级 acceptance 记录用户确认，不能由自动化代填。 |

- states 必含 default 和合同适用状态；非 default 可用 stateEvidence 的同名键引用测试记录或截图。viewports 从 1440、768、390 选择，关键设计全选；沿用样板而少于三档时填 viewportReason。每个声明视口必须有唯一一张 default PNG，附 route 对应的 state、width、path、sha256。追加的状态截图也校验文件与哈希。
- 历史 v1 仍按原结构核验，不能把其原始 PASS、FAIL、ACCEPTED 改名。启用 v2 项目在 state.md 写 `- UI 证据协议: 2`；原有记录只通过 `- UI v1 历史快照: slug:sha256 ...` 固定原 JSON，不为新证据重新登记旧格式。新记录不需要 slop、rubric、子代理轮次或评审员字段。
- `sdlc-check.mjs --root <项目根> --ui-only` 核验当前证据，`--strict-ui` 同时执行完整项目门禁。检查器只验证文件、结构与已记录结果，不会执行应用或判断审美。旧证据、基准或代码发生变化时按实际复测，不得只刷新哈希。
