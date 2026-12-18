---
description: sdlc:architecture — 架构设计阶段：系统上下文、包图与依赖规则、部署形态；类/接口/数据细节随功能设计增量补全。
---

# sdlc:architecture

## 目的

把需求规格转成可演进的架构基线：系统上下文、包结构与依赖规则、部署形态。架构设计只写跨功能结构，不一次性展开类、接口、数据库表与测试用例；这些细节在 `sdlc:build` 中按功能写入 `build/<feature>/功能设计.md`，并在 `architecture/功能实现索引.md` 登记定位。

## 前置

- 需求基线已冻结。
- 读取 `requirements/需求规格.md`、`research/调研报告.md`、`references/artifact-contracts.md`、`references/traceability.md`。

## 沟通范式

每轮只问一个决策点，顺序：

1. 架构风格与系统上下文：用户确认。
2. 包划分、职责与依赖规则：用户确认。
3. 部署形态与环境：用户确认。

需求冲突先问；不替用户选架构风格。

## 步骤

1. 读取需求规格、调研报告与 NFR；按 `references/diagram-renderers.md` 解析图表渲染器（宿主 UML/图表 skill 优先；没有则内部 SVG），写入 `state.md` 的「图表渲染器」。
2. **系统上下文**：画系统边界、外部系统、数据流与信任边界；保留可编辑源文件，渲染 SVG/PNG。
3. **包图与依赖规则**：从 REQ 推导模块与目录结构；分配 `PKG-<feature>-<nn>`，每条 REQ 至少映射到一个包；写清依赖方向、逻辑模块与物理层、前后端/AI 边界。保留可编辑源文件，渲染 SVG/PNG。
4. **部署与环境**：写开发、测试/部署形态，服务、端口、健康检查与启动顺序；不写具体类/表/接口 schema。
5. 写 `architecture/架构设计.md`（用 `assets/templates/架构设计.md`）与图。
6. 用 `assets/templates/接口文档.md` 与 `assets/templates/数据库表.md` 创建 `architecture/接口文档.md`、`architecture/数据库表.md` 骨架（通用约定 + 后续功能节占位）；本阶段不写具体 API/表，随 build 按功能追加。
7. 创建或更新 `architecture/功能实现索引.md`（用 `assets/templates/功能实现索引.md`）；已有功能保留行，新功能待 build 登记。
8. 更新 `traceability.md` 的 PKG 映射；不分配 CLS/API/TBL，它们随 build 的功能设计、接口文档、数据库表登记。
9. 运行检查器；修复 GAP。
10. 展示系统上下文、包映射与部署摘要；用户明确确认后冻结架构基线。

## 产物

- `architecture/架构设计.md`
- `architecture/接口文档.md`（骨架）
- `architecture/数据库表.md`（骨架）
- `architecture/功能实现索引.md`
- `architecture/diagrams/` 下的系统上下文图与包图（可编辑源文件 + SVG/PNG）
- `traceability.md` 中的 PKG 记录

## 出口检查

- 系统上下文、包图与依赖规则、部署形态齐全。
- 每条 REQ 映射到至少一个 PKG。
- 接口文档与数据库表骨架已创建；本阶段不写具体 API/表。
- 不出现类字段、接口 schema、表列或测试用例；这些属于功能设计、接口文档、数据库表。
- 功能实现索引已创建，表头包含类/算法、接口、数据库、测试增量定位。
- 图有可编辑源文件与 SVG/PNG 产物；改图先改源文件。
- 用户明确确认。

## 失败与阻断

- REQ 无包映射：停止，补包/职责，不进入 build。
- 需求冲突或缺失：回到需求阶段，不静默改需求。
- 架构设计开始写类字段/表列/schema：停止，移入功能设计模板。
- 图无法渲染：先修源文件；确实无法渲染时明确报告未做渲染检查，不宣称已审图。
