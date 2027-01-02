# sdlc-workflow

可移植的软件工程 Skill，版本 3.0.1。保留整个目录放到宿主可发现的位置。支持自然语言或命令别名，按 [SKILL.md](SKILL.md) 路由。普通使用无需先启动服务或安装单独的 IDE 插件。只在需要本包检查、检索脚本时使用 Node.js 18 及以上版本。

## 选择入口

| 目标 | 读取范围 |
| --- | --- |
| 了解进度或已有实现 | [sdlc:status](commands/sdlc-status.md) 只读短卡及所问资料。明确的小修直接定位实际改动点。 |
| 新项目 | [sdlc:init](commands/sdlc-init.md) 建立最小状态、索引和追踪表，再进入 [sdlc:research](commands/sdlc-research.md)。 |
| 新增需求 | [sdlc:requirements](commands/sdlc-requirements.md) 提炼单图和验收结果，技术边界变化时再用 [sdlc:architecture](commands/sdlc-architecture.md)。 |
| 已明确的新功能或维护 | [sdlc:build](commands/sdlc-build.md) 定位详细设计与风险。按影响加载 [sdlc:ui](commands/sdlc-ui.md)、[sdlc:test](commands/sdlc-test.md)。 |
| 独立工程工作 | [sdlc:standards](commands/sdlc-standards.md)、[sdlc:test](commands/sdlc-test.md)、[sdlc:ci](commands/sdlc-ci.md) 分别制定规范、测试或流水线策略。 |
| 历史项目 | 复用原资料，默认懒迁移。主动要求 [sdlc:upgrade](commands/sdlc-upgrade.md) 时才整体升级。 |

## 目标项目资料

下表位置相对 `.BearWhite/sdlc-workflow/`。只有实际形成的资料才写入索引，已有项目按原位置登记。细则见[产物归属](references/artifact-contracts.md)。

```text
state.md                       项目进度与唯一工作流版本
feature-index.json             资料路径、当前功能和依赖
traceability.md                来源、需求、实现、用例与验证关系
research/
  调研报告.md                   访谈和竞品材料放 interviews/、competitors/
requirements/
  需求规格.md                   行为、验收标准和质量目标
  flows/<id>/业务流程图.svg     主线、边界与异常共图，保留同名图源
architecture/
  技术调研.md                   选型比较与架构级算法
  架构设计.md                   系统、包和部署图放 diagrams/
  接口文档.md
  数据库表.md
  功能实现索引.md
standards/工程规范.md           八类规则和工具映射
ui/design.md                   全局规范及正式设计变量，按需登记组件和候选表
tests/测试计划.md               策略及按功能展开的测试用例
ci/CI设计.md                    触发、依赖、耗时和失败策略
design/<id>/
  详细设计.md                   调用、规则、局部算法与验证风险，协作图放 diagrams/
  UI设计.md                    各页嵌入 mockups/ 下的目标效果图
  测试报告.md                   实际执行与断言证据
  验收记录.json                 有界面时的人工体验结果
```

源码、可执行测试、静态工具及流水线配置放回目标项目自己的位置。用户授权 Git 操作时可交给独立的 `git-commit`，长期集成策略在仓库根 `.commit-policy.md`，运行快照在 `.BearWhite/.git-commit/commit-policy.md`。设计、验收、集成和发布权限各自独立。

## 只读检索与检查

从目标项目根运行，替换 `<skill>` 为当前包的路径。全局资源可不带功能编号；`design` 和 `history` 需要指定功能。

```text
node <skill>/scripts/resource-catalog.mjs --domain business --list
node <skill>/scripts/business-resource-search.mjs --resource standards --section 包依赖
node <skill>/scripts/business-resource-search.mjs --feature login --resource tests --id TC-login-I-01
node <skill>/scripts/sdlc-check.mjs --summary
```

最后一条用于工程完整性检查，CI 可换为 `--json`。两者都执行全量工程检查，退出 0 表示结构检查通过，1 表示存在缺口，2 表示调用或工具错误。检查器验证索引、流程图、AC/NFR 与 TC 关联、正式交付的通过结论对应的逐项证据记录、适用的[界面规则](references/ui-engineering/ui-validation.md)和目标效果图引用，不能证明业务运行通过或代替用户验收。资源一致性已集成，排查时才单独运行 `resource-consistency-check.mjs`。详见[追踪](references/traceability.md)、[宿主兼容](references/host-compatibility.md)和[图表渲染](references/diagram-renderers.md)。

## 维护与验证

只在修改包时从本目录执行 `node --test`。测试使用临时项目，覆盖按需查询、旧项目、流程图、验收点映射、效果图、UI 规则和真实验收证据约束。版本兼容规则由工作流入口按需加载，检查脚本不会执行项目迁移。
