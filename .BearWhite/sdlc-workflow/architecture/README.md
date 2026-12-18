# architecture 目录索引

- 日期: 2026-12-14
- 用途: 当前架构工作文档与跨功能图
- 结构: 只放当前工作文档与当前图；功能图与功能设计一起放在 `build/<feature>/`
- 图源: 当前图以同名 `.puml`（PlantUML）为图源；`SVG` 是矢量产物，`PNG` 是预览
- 目录约定: 架构图源与矢量放 `diagrams/`；`.png` 预览与 `.md` 同级

## 1. 当前文档

| 文件 | 作用 | 状态 |
|---|---|---|
| [架构设计.md](架构设计.md) | 系统上下文、包图与依赖规则、部署形态 | 工作文档 |
| [接口文档.md](接口文档.md) | API 维护视图：方法/路径、鉴权、请求/响应、错误码、来源 AC；设计视图见功能设计 §5 | 工作文档 |
| [数据库表.md](数据库表.md) | 表维护视图：列、类型、约束、索引、迁移文件；设计视图见功能设计 §6 | 工作文档 |
| [功能实现索引.md](功能实现索引.md) | 每个功能的类/算法、接口、数据库、测试增量定位 | 工作文档 |
| `sdlc-workflow` skill 的 `assets/templates/功能设计.md` | 功能设计的固定结构：流程、文件、类/算法；接口/表/测试分别归接口文档、数据库表、测试计划 | 模板（skill 内） |

## 2. 当前图

| 文件 | 图类型 | 说明 |
|---|---|---|
| [diagrams/架构图.puml](diagrams/架构图.puml) · [SVG](diagrams/架构图.svg) / [PNG](架构图.png) | 系统总览 | 浏览器 → Nginx → Java 业务后台 → Python AI（规划中，未初始化）；数据层含 MySQL、Redis（token allowlist）、RabbitMQ、文件与 Chroma；可观测性层 |
| [diagrams/包图.puml](diagrams/包图.puml) · [SVG](diagrams/包图.svg) / [PNG](包图.png) | 包结构 | `repair-web`、`repair-server`、`repair-ai`；Java 与 Python AI 均按 `controller → service → mapper → entity` 分层，`agent` 含 `tools`（`rag`）与 `llm`，`kb_index` 独立负责索引构建；逻辑模块见图例；`repair-ai` 规划中未初始化 |

- 功能专属图不放架构目录：图源与 SVG 放 `build/<feature>/diagrams/`，PNG 与功能设计同级，随功能归档。
- 架构目录只保留跨功能结构图（系统上下文、包图、部署）；功能图不随架构快照维护。

## 3. 阅读顺序

1. `架构设计.md`：系统边界、包结构和部署形态。
2. `接口文档.md`：API 契约与增量。
3. `数据库表.md`：表结构与增量。
4. `功能实现索引.md`：去哪个功能设计找类/算法，去哪个文档找接口/表/测试。
5. `build/<feature>/功能设计.md`：当前功能的流程、文件与类/算法增量。

## 4. 维护规则

- 架构设计只写跨功能结构（上下文、包、部署）；接口/表在功能设计 §5/§6 有设计视图，在 `接口文档.md`/`数据库表.md` 有维护视图，两处内容一致。
- 测试设计视图在功能设计 §7，维护视图在 `tests/测试计划.md`；设计评审看功能设计，维护代码/测试看维护视图。改动时两处同次同步。
- 功能完成后归档到 `build/archive/<feature>/`，并在功能实现索引改状态。
- 当前图改图先改 `.puml`，再重渲染 SVG/PNG；PNG 预览用 200 DPI。
- PlantUML 渲染命令（本地优先，CJK）：
  ```bash
  python ~/.agents/skills/plantuml/scripts/generate_plantuml.py . out --format svg --cjk
  ```
  无 Docker 时脚本回退本地 `plantuml.jar`（`PLANTUML_JAR` 指向 JAR）。
- PNG 预览用 200 DPI；包图较宽，需放宽 PlantUML 尺寸上限：
  ```bash
  java -DPLANTUML_LIMIT_SIZE=8192 -jar "$PLANTUML_JAR" -tpng -Sdpi=200 -charset UTF-8 diagrams/架构图.puml diagrams/包图.puml
  ```
- 功能图在当前功能目录内渲染，归档时整目录随功能移动，不改图内相对路径。
