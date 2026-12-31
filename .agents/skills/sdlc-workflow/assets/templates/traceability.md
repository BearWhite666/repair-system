# sdlc-workflow 追踪链

## ID 规则

- `INS-<nn>`：用户调研洞察
- `CMP-<nn>`：竞品
- `OSS-<nn>`：开源项目
- `ARC-<nn>`：架构调研
- `REQ-<feature>-<nn>`：功能需求
- `AC-<feature>-<nn>`：验收标准
- `NFR-<feature>-<nn>`：非功能需求
- `FLW-<feature>-<kind>-<nn>`：统一业务流程图中的节点（business / boundary / exception）
- `PKG-<feature>-<nn>`：包
- `CLS-<feature>-<nn>`：类
- `API-<feature>-<nn>`：接口
- `MOD-<feature>-<nn>`：模块间接口
- `TBL-<feature>-<nn>`：数据表
- `TC-<feature>-<level>-<nn>`：测试用例（U/P/I/S/A；E2E 属 S）

## 覆盖矩阵

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
|  |  |  |  |

## 已退役 ID

| ID | 日期 | 原因 | 替代 |
|---|---|---|---|
|  |  |  |  |

## 说明

- 每类事实只在一个权威产物中定义；本文件只记录关系，不重复定义。
- 跨功能引用用 `覆盖: REQ-...` 或 `覆盖: AC-...` 写明。
- 测试迁移逐例关联原实例、需求 TC、目标测试及证据，区分只收集和已执行。
- 页面相关 REQ/AC 引用 `design/<feature>/UI设计.md` 中对应页面章节；业务规则引用功能详细设计。UI 验收证据在 `design/<feature>/验收记录.json`。
- 技术选型引用 `architecture/技术调研.md` 的 ARC，工程约束和验证任务分别引用 `standards/工程规范.md` 和 `ci/CI设计.md`。用例只在 `tests/测试计划.md` 中定义，每行写清实际覆盖的 AC/NFR，不能仅靠同名功能关联。
- 删除 ID 不重用；在「已退役 ID」登记。
