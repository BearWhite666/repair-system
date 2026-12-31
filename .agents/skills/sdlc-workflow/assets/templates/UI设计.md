# <功能名称> · UI 设计

业务规则与权限见 `feature-index.json` 的功能 `path` 所指向的详细设计。通用布局、交互及正式 Token 语义见 `../../ui/design.md`。将以下示例替换为本功能的页面和设计，多个页面分别使用同级 `##` 标题。源码路径尚未确定时可省略 `path`。有适用的全局规则时，在本页 `ui-page` 声明中加可选 `rules`，引用规则 ID 与真实源码范围，见 Skill 的 `references/ui-engineering/ui-validation.md`。

## <页面标题>（example-page）

<!-- ui-page: {"id":"example-page","title":"示例页面","summary":"简述角色在该页面要完成的任务。","path":"web/src/views/ExamplePage.vue","category":"列表管理"} -->

### 用户任务与操作路径

<角色从哪里进入，依次完成哪些关键动作，成功或中断后如何继续。>

### 信息层级与界面结构

<首屏、操作过程和详情分别展示哪些内容，主要、次要和危险操作如何区分。>

### 目标界面效果图

<新页面或重大布局改动时填写。结合 `../../research/competitors/` 中与本页任务相关的竞品线索，说明采用或调整的设计。把效果图放在本功能的 `mockups/` 目录，主要状态和影响任务的关键变化分别标明。图文随设计同步更新。>

![页面主状态](mockups/example-page-main.png)

![页面关键变化](mockups/example-page-key-state.png)

### 交互与状态

<只描述影响任务的交互及状态，包括必要的查询、失败恢复、返回位置或重复提交处理。>

### 复用资源

<记录影响实现的区域、资源 ID 或拟新增名称、选用决定和来源/约束。可用简表区分直接复用、扩展复用、抽离复用、新增组件和页面专属。必要 Token 只记语义及 ID。计划使用明确标注，实施后按真实代码同步差异。公共组件的新建或接口扩展按 Skill 的 `references/ui-engineering/asset-sop.md`写明必要的职责、接口及样式边界。>

### 关键差异与待确认事项

<仅在有业务差异或待确认决定时保留本节。>
