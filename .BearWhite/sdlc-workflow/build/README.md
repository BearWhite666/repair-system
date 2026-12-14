# build 目录说明

- 当前功能：`build/<feature>/功能设计.md`，一个功能只有一个设计文件；流程、文件、类/算法与接口/表/测试的设计视图（§5/§6/§7）都在这里；维护视图在 `architecture/接口文档.md`、`architecture/数据库表.md`、`tests/测试计划.md`，两处内容一致。
- 功能资产：图源与 SVG 放 `build/<feature>/diagrams/`，PNG 与 `功能设计.md` 同级；测试证据放 `build/<feature>/证据/`。
- 测试报告：`build/<feature>/测试报告.md`，只写本功能的执行结果与证据；测试用例在 `tests/测试计划.md`。
- 功能实现索引：每个功能确认后在 `architecture/功能实现索引.md` 追加一行，定位类/算法、接口、数据库、测试增量。
- 完成归档：`build/archive/<feature>/` 放确认后的 `功能设计.md` 基线、`测试报告.md` 与 `功能归档.md`；归档完成后才进入下一个功能。
- 当前状态：`auth/` 为当前功能，实施基线已复制到 `archive/auth/功能设计.md`；U/P/I/S（含 E2E）已通过并留证据，A 层 UAT 待用户验收，`archive/auth/功能归档.md` 待复查通过后补。