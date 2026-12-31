# sdlc-workflow

可移植的软件工程 Skill。把整个目录放到宿主发现项目 Skill 的位置；入口是 [SKILL.md](SKILL.md)。安装不应改业务、覆盖项目状态或启动服务。

从项目根运行，命令如 `sdlc:status`、`sdlc:requirements`、`sdlc:build`；不支持命令别名的宿主直接读取对应的 `commands/sdlc-*.md`。尚未建立工程记录的新项目从 `sdlc:init` 开始；日常小修改不因此重做立项。检查脚本需 Node.js，可加 `--root <项目根>`。只需要看一次进度时不必做完整检查。AI 资源登记的一致性由 `node <skill>/scripts/resource-consistency-check.mjs --root <项目根>` 单独诊断；正式交付已由 `sdlc-check.mjs` 统一调用，不重复挂 CI Job。

- 任务选择、协议入口：[使用说明](SKILL.md)。
- [既有项目接入、功能文档与资源索引](references/artifact-contracts.md)。
- [界面设计、页面检索和开发衔接](commands/sdlc-ui.md)，适用时使用[功能 UI 设计模板](assets/templates/UI设计.md)。已声明的 [UI 规则](references/ui-engineering/ui-validation.md)随原 SDLC 静态门禁运行。
- 宿主差异：[host-compatibility.md](references/host-compatibility.md)；画工程图时再看 [diagram-renderers.md](references/diagram-renderers.md)。
