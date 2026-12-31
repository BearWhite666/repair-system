---
description: sdlc:architecture — 建立或增量更新系统架构快照，将功能内部实现留给对应详细设计。
---

# 架构设计

`architecture/架构设计.md` 回答「系统**现在**由哪些部分组成、如何相互作用、怎样运行」。不把它写成开发日志，也不把全部功能类、方法、表和测试塞进一个文件。

为既有项目做增量架构设计时，如果不了解受影响模块、共享契约、数据或依赖，从项目根检索相关架构、接口和数据资源。按需追加需求及业务详细设计。以下示例以 `inventory` 作为功能 ID：

```text
node <skill>/scripts/resource-catalog.mjs --domain business --list
node <skill>/scripts/resource-catalog.mjs --domain business --feature inventory
node <skill>/scripts/business-resource-search.mjs --feature inventory --resource architecture
node <skill>/scripts/business-resource-search.mjs --feature inventory --resource api
node <skill>/scripts/business-resource-search.mjs --feature inventory --resource data
```

已有功能 ID 时直接查询所需资源，按需用 `--section` 或 `--id` 缩小范围。资源未命中、未解析或存在冲突时定向核对原文；架构判断结合实际代码与部署。上下文充分、已定位原文或小修不影响架构时，无需再查询。从零初始化先建立空索引，在文档生成后登记真实路径；已有项目首次接入先核对和登记既存来源。

1. 从需求、流程、质量目标和现有约束找出待决问题。已有资料可用 `node <skill>/scripts/business-resource-search.mjs --resource technology` 定位。按[技术调研模板](../assets/templates/技术调研.md)在 `architecture/技术调研.md` 记录成熟架构、框架、开源实现及影响资源或系统边界的算法，登记 `businessResources.technology`。核实来源与适用前提，比较维护成本、性能、可靠性、扩展和资源需求。证据不足时做最小可行性验证。
2. 完整项目从范围、NFR 与系统上下文出发，明确外部依赖、信任边界、模块职责、依赖方向、核心数据流与部署拓扑；记录取舍和不能违反的约束。已有系统先对照实际代码和部署，不把拟建方案描述为已部署。
3. 只在跨模块职责/契约、共享数据所有权、部署、依赖方向或系统级质量约束改变时更新受影响段落和图；功能内部算法和局部业务参数由该功能详细设计维护，页面设计按[界面协议](sdlc-ui.md)维护。不要规定「每做几个功能就重写架构」。
4. 跨功能稳定契约进入现有接口/表维护入口，保留 ID 和锚点。形成架构、接口和数据文档后，在索引的 `businessResources` 下分别用 `architecture`、`api` 和 `data` 登记真实路径。参考[归属表](../references/artifact-contracts.md)。架构图放 `architecture/diagrams/`，先改可编辑源；类协作或事务时序放功能目录。只读当前变更所需图和文档。
5. 核查受影响模块是否同意契约、是否可独立实施/演进、升级如何兼容和恢复。将架构级选择与风险给用户决定；包图标明包与实际源码的映射、允许依赖、禁止跨层和循环关系，为工具检查提供依据。完整项目确认后进入[工程规范设计](sdlc-standards.md)，已有项目只同步变化的规则并返回当前功能。设计确认不授权生产变更。
