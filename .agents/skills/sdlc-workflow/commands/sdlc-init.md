---
description: sdlc:init — 为新项目建立最小状态和功能索引，既有项目恢复而非覆盖。
---

# 初始化或接入项目

1. 先遵循 [Skill 入口](../SKILL.md)的版本和任务路由。核对目标仓库、工作树、项目约束与请求，判断[任务类型](../SKILL.md)。查询不写文件；已有项目的小修不因缺一张模板就重走立项。
2. 检查项目根下 `.BearWhite/sdlc-workflow/`。已有资料按[升级协议](sdlc-upgrade.md)按需接入，已有状态与索引时保留原文，转[恢复进度](sdlc-status.md)；遇到未知同名文件，先说明冲突，绝不覆盖或移动。
3. 新项目首次需要正式记录时，用[状态模板](../assets/templates/state.md)登记入口版本和真实任务，用[追踪模板](../assets/templates/traceability.md)建立 `traceability.md`，再按[索引模板](../assets/templates/feature-index.json)创建 `feature-index.json`（初始功能清单可为空）。其他目录与文件随实际阶段建立。创建调研、需求、技术调研、架构、接口、数据、工程规范、测试、CI 和状态资料时，将真实位置按[资源键](../references/artifact-contracts.md)登记到 `businessResources`；UI 尚未确定时保留 `ui:null`，确认后只登记真实路径。索引使用仓库根相对路径。新任务不创建实施归档目录。旧项目只登记当前权威来源，遵从[增量迁移](../references/artifact-contracts.md)。
4. 告知已知目标、当前任务类型和下一步；需要用户选择的只问尚未决定的内容。完整项目下一步是调研；维护任务定位受影响的现存合同。首次建立或改动工程结构时运行 `sdlc-check.mjs --summary` 并解释缺口，不伪造未来产物。
