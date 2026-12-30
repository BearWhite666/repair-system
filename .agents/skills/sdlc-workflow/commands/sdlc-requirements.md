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

1. 按功能写清角色、触发条件、输入、输出、正常行为、禁止行为、失败后谁能怎么处理。改变既有行为时并列写旧行为、新行为、不变范围；关键分歧请用户确认。
2. 为当前范围定义可观察的 REQ/AC、可度量的 NFR（目标、测量方法、适用环境），关联来源；将未实施项登记在功能索引，不提前生成全项目测试用例。
3. 对需要建模的正式需求使用 [三视图规范](../references/diagram-standards.md)：正常主流程、边界判断、异常分支共用稳定节点 ID，源文件留在 `requirements/flows/<feature>/`；区分可见降级与纯后台补偿。已满足要求的未变图不重画；确需改图再读[渲染说明](../references/diagram-renderers.md)。
4. 更新 `requirements/需求规格.md` 对应章节与追踪关系；按[产物契约](../references/artifact-contracts.md)记录适用证据。向用户确认真正改变的产品范围/取舍；已明确的小修不要求再确认同一行为。
