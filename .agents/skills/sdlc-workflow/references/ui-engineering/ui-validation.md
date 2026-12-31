# 从确认设计到真实体验

1. 对新页面或交互方向，用用户关心的工作场景说明「谁，在什么页，下一步要做什么」，给出能判断方向的设计，等用户确认。已有页面上明确的小调整直接使用该指令，不再索要设计确认。
2. 在用户确认的方向内实施已选组件、主题 Token 与业务接口。规则检查由既有 SDLC 静态入口统一调度。专项排查可定位到受影响规则，日常交付沿用项目的开发与上传要求。
3. 交付可以体验的页面或本地入口。告诉用户角色、操作和对应版本。例如：「维修工 → 我的任务 → 选中工单 → 完成维修；照片可选」。用户反馈哪处不合用就修哪处，不替他预判喜好。
4. 用户体验后明确确认最终改动，才按 [人工验收记录](ui-evidence.md) 留一份记录。未确认写「等你体验」，不写「已验收」。组件复用、Token、静态工程和真实业务检查的失败照常阻断集成。

## 工程规则契约

规则按页面设计中确认的职责和适用范围启用。全局定义位于索引 `ui.design` 指向的现有设计规范，页面仅在自己的 `ui-page` 声明中引用。项目按现有索引定位规范、正式资产与 UI 源码。查规则详情用 `node <skill>/scripts/ui-resource-search.mjs --kind rule --id <规则ID>`，查页面设计及引用用 `--kind page --id <页面ID>`。旧页面无规则引用时沿用现有检查。

### 全局定义

在对应规范小节中放一条独立的单行 `ui-rule` Markdown 注释。以下围栏仅演示语法，组件 ID、属性、变量和变体应核对真实源码及正式资产表。

```md
<!-- ui-rule: {"id":"detail-panel","requiredComponent":"DetailPanel","forbiddenComponents":["example-ui/Panel"],"protectedStyles":[{"selector":".panel-title","properties":["font-size","color"]}],"protectedVariables":["--panel-title-size"],"allowedVariants":["default","wide"]} -->
```

- `id` 稳定唯一，使用小写字母和数字，词间用单个连字符。`requiredComponent` 是正式组件 ID，也是受保护样式的属主。`forbiddenComponents` 列稳定资产 ID，第三方组件使用资产表中的库与组件标识（如 `example-ui/Panel`）。`requireUsage` 默认 `true`，要求真实渲染指定组件；仅校验样式时用 `false` 并声明非空的保护样式或变量。
- `protectedStyles` 按真实内部选择器列出受保护的 CSS 属性，`protectedVariables` 仅列明确禁止调用方局部覆写的变量。`allowedVariants` 是组件实际提供的语义变体名数组。仅组件使用约束可省略这些样式字段。
- 围栏中的示例及嵌在其他注释中的说明不构成规则。脚本按实际声明核验，不从页面名、外观、代码相似度或自然语言推断适用性。

### 页面引用

在现有单行 `ui-page` 元数据填可选 `rules` 数组。以下仅演示字段。

```json
{"rules":[{"id":"detail-panel","scope":{"kind":"region","path":"src/views/ExamplePage.vue","anchor":"[data-ui-region='detail']"},"exceptions":[{"anchor":"[data-ui-instance='aux-panel']","component":"example-ui/Panel","reason":"辅助面板采用独立交互"}]}]}
```

`scope.path` 是项目根相对路径，在已登记的 UI 源根中，且应与页面真实路由或组件依赖相符。整文件适用用 `kind: "file"` 并省略 `anchor`。区域适用用 `kind: "region"`，由 `anchor` 唯一定位真实源码区域。优先沿用已有稳定结构和选择器。缺失、歧义或不相关的范围阻断检查。例外仅适用于本范围内由 `anchor` 唯一命中的指定禁止组件实例，并记录实际 `reason`。该实例豁免不取消公共组件实际使用或样式保护检查。

### 适配器与静态门禁

项目在 `scripts/ui-rule-adapter.mjs` 以具名导出提供同步函数 `checkUIRule({root, rule, page, scope, exceptions, assets, sourceRoots})`。其中 `assets` 为正式组件的 Map；返回 `{issues, warnings}`，列表项为 `{path, line, message, code}`，描述来源位置、规则、违规或未覆盖情况及可行修复。项目适配器复用项目已有模板、依赖和 CSS 解析能力，通用检查负责声明与引用等确定性契约。已声明范围缺少必需解析能力时报告阻塞。

Vue 项目使用索引中的静态路由证据。其他框架须登记 `ui.routeSources`，并在同一适配器导出同步函数 `resolveRulePage({root, id, routeSources, sourceRoots})`。从路由源码唯一定位页面后返回 `{path, route}`，无法确认时明确报错。通用检查核对源根边界及页面声明路径。

- 依据真实模板渲染、导入别名和必要的组件依赖核对指定组件用途及直接底层绕过。仅导入不算渲染，公共组件内部合法封装及未启用规则的区域照常使用。
- 核对调用方静态 class/style/属性、可确定的复合选择器、深层及全局选择器和局部变量覆写。合法 Token 也可能越过保护边界。允许组件自身声明、显式变体、外部布局和业务插槽样式。动态类或无法确定的覆盖应明确报告未解析或未覆盖，避免将模糊匹配或截图相似度当作违规证据。
- 通过现有 `sdlc-check.mjs` 及原 CI 静态门禁执行；技术结果记录为工程证据，用户体验继续按本页人工验收及记录流程确认。
