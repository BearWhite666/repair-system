# 图表渲染能力选择

## 目标

`sdlc-workflow` 不绑定单一绘图工具。画新图时先复用已验证且适用的项目渲染器；只有缺失、换宿主或需求不匹配时才重新发现：**优先使用宿主已有的 UML/图表 skill**；没有可用 skill 时，**降级到内部 SVG 实现**。不要把 PlantUML、Mermaid 或任何具体工具写死进阶段命令。

## 解析顺序

### 1. 宿主 skill（优先）

- 在确需发现工具时运行 `node <skill>/scripts/find-diagram-skill.mjs` 扫描项目级与用户级 skill 目录；也可以直接读取当前会话的 available skills 列表。
- 关键词：`uml`、`diagram`、`plantuml`、`mermaid`、`graphviz`、`drawio`、`excalidraw`、`class diagram`、`activity diagram`、`package diagram`、`component diagram`、`er diagram`、`流程图`、`类图`、`架构图`、`包图`。
- 选择满足以下条件的 skill：
  - 支持目标图类型（类图/活动图/组件图/包图/ER 图）；
  - 能本地渲染，或至少有本地回退链；
  - 不会把私有架构、需求或源码上传到公共渲染服务。
- 读取该 skill 的 `SKILL.md`，按它的流程生成源文件与 SVG/PNG；不要绕过它的回退链。
- 把选择写入 `state.md`：`图表渲染器: <skill 名>`。

### 2. 内部实现（降级）

- 没有合适 skill 时，直接生成 SVG（脚本或手写），PNG 用本机浏览器、ImageMagick 或其他本地工具导出。
- 需求三视图按 `flow-*` 标记契约生成，检查器按 SVG 模式严格校验：
  - 元素 `class`：`flow-start`、`flow-end`、`flow-action`、`flow-decision`、`flow-guard`、`flow-terminal`、`flow-exception`、`flow-subprocess`。
  - 箭头 marker：`flow-arrow`（实线）、`flow-arrow-red`（异常虚线）。
  - 节点 ID：业务 `FLW-<feature>-business-nn`；边界图另有 `FLW-<feature>-boundary-nn`；异常图另有 `FLW-<feature>-exception-nn`。
- 架构图、包图、类图、ER 图按标准 UML 语义绘制；保留可编辑源文件或 SVG 源。
- 记录 `图表渲染器: internal-svg`。

### 3. 无法渲染

- 保留源文件/文本，明确报告「未做视觉渲染检查」，并在风险中登记。
- 不得伪造 SVG/PNG，不得宣称已审图。

## 统一产物契约

- 图名固定：`业务流程图.svg`、`边界流程图.svg`、`异常流程图.svg`、`架构图.svg`、`包图.svg`、`类图.svg`、`类图-<feature>.svg`、`ER图.svg`；同名 PNG 为预览。
- 可编辑源文件与图同名，扩展名随渲染器：`.puml`、`.mmd`、`.drawio`、`.excalidraw`；没有独立源格式时，SVG 即源文件。
- 改图先改源文件，再重渲染；不手改 SVG/PNG。
- 不同渲染器不得改变图的语义、节点 ID、覆盖关系与视觉底线（黑白/单色、标准 UML 语义）。

## 检查器识别

- `.puml`：按 PlantUML 活动图/类图构造校验。
- `.mmd`：按 Mermaid flowchart 构造校验（`flowchart`/`graph`、`-.->`、`FLW-` ID）。
- 其他或无独立源：校验 SVG 根、`viewBox`、`FLW-` ID；若 SVG 带 `flow-*` 标记，按内部 SVG 契约严格校验。

## 选择记录

- `state.md` 增加一行：`图表渲染器: <skill 名 | internal-svg | 未选择>`。
- 同一阶段尽量使用同一个渲染器，避免同一批图风格不一致；切换渲染器时在变更记录里写明原因。
- 渲染器不可用（Docker 未启动、公共服务的网络不可达等）时，走该 skill 的本地回退；仍不可用再降级到内部实现。
