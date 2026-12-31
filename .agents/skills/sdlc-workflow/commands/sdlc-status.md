---
description: sdlc:status — 从当前功能的短卡和权威证据恢复工作，不默认通读全仓。
---

# 查询或恢复进度

1. 按 [Skill 入口](../SKILL.md)只读比较工作流版本。读 `state.md` 顶部短卡：哪个功能、做到哪、已确认决定、版本/截至时间、下一步、阻塞和证据入口。如果请求指向另一个功能，以请求为准，通过 `feature-index.json` 定位它的现行或历史来源。
2. 只取决定下一步的章节或 ID。例：在项目根运行 `node <skill>/scripts/business-resource-search.mjs --feature <id> --resource tests --id <TC-ID>`。默认返回带路径和行号的 JSON；`--format text` 可用于人工浏览。使用 `--section` 可指定精确章节标题或 `overview` 和资源名。全局资料支持不指定功能，例如 `node <skill>/scripts/business-resource-search.mjs --resource standards --section 注释`。可选全局资源为 `research/requirements/technology/architecture/api/data/standards/tests/ci/state`，`design/history` 需要 `--feature`。显式 `--resource` 限定单一来源，必要时再主动扩大范围；`--root` 默认为当前项目根。类、方法、行为是否已上线不能仅凭计划推断；按问题核对当前改动、部署版本、验收消息或对应 CI run。没有项目访问时明说未核验。
3. 区分「设计已确认」「已实现，未验证」「技术验证通过，待用户体验」「已验收」「已部署」；不要将其中之一当成其他结论。历史报告不是当前运行状态。普通进度查询不改状态、不触发全量测试。
4. 用户想继续时，按[状态规则](../references/state-and-gates.md)在当前自然阶段接续。只有完整性自检或交付确实需要时才运行全局检查：`sdlc-check.mjs --summary`。汇报一个可执行的下一步，避免仅回复命令或内部代号。
