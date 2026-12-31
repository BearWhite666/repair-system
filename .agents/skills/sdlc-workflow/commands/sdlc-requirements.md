---
description: sdlc:requirements — 明确项目与功能边界、可观察行为、验收标准和可测指标。
---

# 需求分析

从已确认的目标与需要的调研结论出发。完整项目明确角色、核心场景、优先顺序、暂不实施项和系统级约束。

维护既有项目时，若上下文不足以确定已生效规则、需求冲突或本次不变范围，先定位相关功能的需求和所引用的业务设计章节。以下命令从项目根运行，将 `inventory` 和 `REQ-inventory-01` 分别换成项目中的实际功能 ID 和需求编号。

```text
node <skill>/scripts/resource-catalog.mjs --domain business --list
node <skill>/scripts/resource-catalog.mjs --domain business --feature inventory
node <skill>/scripts/business-resource-search.mjs --feature inventory --resource requirements
node <skill>/scripts/business-resource-search.mjs --feature inventory --resource design --id REQ-inventory-01
```

已有功能 ID 时直接查询所需资源，按需用 `--section` 或 `--id` 缩小范围。资源未命中、未解析或存在冲突时定向核对原文。已定位原文或上下文充分时直接使用；明确的小修只取其所需资料。从零初始化先建立空索引，文档实际生成后登记路径；已有项目首次接入先核对并登记真实既存来源，再按需检索。

1. 从用户痛点、竞品材料或明确的新增需求提取候选功能。按功能写清角色、触发条件、输入、输出、正常行为、禁止行为、失败后谁能怎么处理。改变既有行为时并列写旧行为、新行为、不变范围；关键分歧请用户确认。
2. 为每个正式功能在 `requirements/flows/<feature>/` 维护[一张业务流程图](../references/diagram-standards.md)，串联正常、边界与异常路径。沿每个出口反查遗漏规则、状态变化和禁止的副作用，补回功能定义。正文引用 SVG。只在改图时读[渲染说明](../references/diagram-renderers.md)，未触及的旧三图保持原位。
3. 从可观察结果提炼 AC。每行明确 REQ、流程节点、给定条件、操作、预期反馈与数据后果。性能、可靠性等 NFR 写明目标、测量方法、适用环境与影响范围。此时不预生成全部测试用例。
4. 按[需求模板](../assets/templates/需求规格.md)维护 `requirements/需求规格.md`，在索引的 `businessResources.requirements` 登记真实路径，并登记相关功能，未实施项在索引中保留为 `planned`。按[产物契约](../references/artifact-contracts.md)同步追踪关系。只确认变化的产品取舍。需要更新系统边界或技术约束时转架构，否则在用户继续实施时进入相应功能详细设计。
