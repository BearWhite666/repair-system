# 追踪链

## 目的

用一套稳定的 ID 把「调研 → 需求 → 架构 → 功能设计 → 代码 → 测试」串起来，让覆盖缺口可以被机械检查，让实现增量可以反查。`traceability.md` 由 Agent 维护，用户主要用它在大项目里定位关系。

## ID 语法

```text
INS-<nn>
CMP-<nn>
OSS-<nn>
ARC-<nn>
REQ-<feature>-<nn>
AC-<feature>-<nn>
NFR-<feature>-<nn>
FLW-<feature>-<view>-<nn>
PKG-<feature>-<nn>
CLS-<feature>-<nn>
API-<feature>-<nn>
MOD-<feature>-<nn>
TBL-<feature>-<nn>
TC-<feature>-<level>-<nn>
```

- `<feature>` 使用小写字母、数字与连字符，例如 `auth`、`order-list`。
- `<view>` 取 `business`、`boundary`、`exception`。
- `<level>` 取 `U`、`P`、`I`、`S`、`A`；E2E 属 `S`。
- `<nn>` 为两位数字；超过 99 时用三位，保持递增。
- ID 区分大小写；引用时必须逐字一致。

## 覆盖规则

1. **REQ → AC**：每个 `REQ-` 至少一个 `AC-`。默认同 feature slug；跨功能验收在 AC 文本写 `覆盖: REQ-x-01, REQ-y-01`。
2. **AC → TC**：每个 `AC-` 至少一个 `TC-`。默认同 feature slug；跨功能用例在 TC 文本写 `覆盖: AC-x-01, AC-y-01`；TC 必须写设计依据（覆盖准则/辅助方法→具体准则）。
3. **NFR → 验证方法 → TC**：每个 `NFR-` 的定义行必须写指标、目标与测量方法；并至少一个 `TC-` 覆盖它。跨功能 NFR 用 `NFR-global-<nn>`，TC 文本写 `覆盖: NFR-global-01`。
4. **REQ → 设计元素**：每个 `REQ-` 至少映射到一个 `PKG-`、`CLS-`、`API-`、`MOD-` 或 `TBL-`。默认同 feature slug；跨功能映射在设计元素行写 `覆盖: REQ-x-01`。
5. **设计元素 → REQ**：每个设计元素至少写一个 `覆盖: REQ-...` 或同 slug 的 REQ；防止无需求来源的设计。
6. **REQ → 功能设计/接口文档/数据库表/测试计划**：接口设计视图在功能设计 §5、维护视图在 `architecture/接口文档.md`；数据库设计视图在 §6、维护视图在 `architecture/数据库表.md`；类/算法在 §4；测试增量设计视图在 §7、维护视图在 `tests/测试计划.md`。`architecture/功能实现索引.md` 给每个功能一行定位。
7. **TC → 证据**：每个 `TC-` 在 `build/<feature>/测试报告.md` 中有结果与证据路径；未执行或未通过必须写明状态。
8. **REQ/AC → UI**：有 UI 的功能在功能设计 §3.1 页面合同中写明覆盖的 REQ/AC；UI 验收证据在 `build/<feature>/证据/UI验收.md`。`design.md` 不写页面映射，只写项目级标准。
9. **UI 决策 → Pro Max 记录**：`design.md` 与 §3.1 引用 `ui/UI-UX-Pro-Max决策记录.md` 的条目，不复制查询结果与理由。

## 追踪矩阵

`traceability.md` 是 Agent 维护的可读覆盖视图，不替代各产物中的定义。建议格式：

```markdown
## 覆盖矩阵

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| REQ-auth-01 | AC-auth-01 | 需求验收 | 需求规格 §3.13 |
| AC-auth-01 | TC-auth-U-01 | 单元验证 | tests/测试计划.md |
| REQ-auth-01 | PKG-auth-01 | 包映射 | architecture/架构设计.md §2 |
| REQ-auth-01 | CLS-auth-01 | 类/算法增量 | build/auth/功能设计.md §4 |
| REQ-auth-01 | API-auth-01 | 接口增量（设计/维护） | build/auth/功能设计.md §5 / architecture/接口文档.md auth |
| REQ-auth-01 | TBL-auth-01 | 表增量（设计/维护） | build/auth/功能设计.md §6 / architecture/数据库表.md auth |
| NFR-global-04 | TC-auth-I-01 | 安全验证 | tests/测试计划.md |
```

规则：

- 每行至少一个上游与一个下游；关系写具体（需求验收、单元验证、包映射、功能增量等）。
- 证据列写章节、文件或命令，不写「见文档」。
- 矩阵可以按 feature 分区，但 ID 不得重复定义。
- 删除或替换 ID 时，在矩阵末尾追加 retired 记录；不复用旧 ID。

## 更新时机

- 需求阶段：分配 REQ、AC、NFR、FLW；建立 REQ→AC、NFR 验证方法。
- 架构阶段：分配 PKG；建立 REQ→包映射；创建 `architecture/接口文档.md`、`architecture/数据库表.md`、`architecture/功能实现索引.md` 骨架。
- UI 阶段：写 `ui/design.md` 与 `ui/UI-UX-Pro-Max决策记录.md`；不分配页面 ID，页面合同在功能设计 §3.1。
- 功能设计：分配 CLS；类/算法进功能设计 §4；API 设计视图进 §5、维护视图进接口文档；TBL 设计视图进 §6、维护视图进数据库表；测试增量设计视图进 §7、维护视图进 `tests/测试计划.md`；有 UI 时写 §3.1 页面合同与布局决策。
- 测试迁移：用 `tests/测试迁移矩阵.json` 关联旧实例、TC、实际新增与既有覆盖、保留去向和证据；每个参数化实例单独追踪。
- 编码与测试：为 TC 填结果与证据，写 `build/<feature>/测试报告.md`；适用的视觉门结果写 `build/<feature>/证据/UI验收.md`；工程改动的运行输入判定和门禁结果进入测试报告；为功能设计/归档登记 feature slug；更新功能实现索引状态。

## 检查器如何判定

`scripts/sdlc-check.mjs` 使用以下启发式：

- 从所有 Markdown 产物中提取 ID；按前缀与 feature slug 分组。
- 对每个 REQ，查找同 slug 的 AC，或 AC 文本中的精确 REQ 引用。
- 对每个 AC，查找同 slug 的 TC，或 TC 文本中的精确 AC 引用。
- 对每个 NFR，查找含「验证」「测量」「方法」的定义行，并查找同 slug 或精确引用的 TC。
- 对每个 REQ，查找同 slug 的设计元素，或设计元素文本中的精确 REQ 引用。
- 对每个 `build/<feature-id>/功能设计.md`，检查 `build/<feature-id>/测试报告.md`、`build/archive/<feature-id>/功能设计.md` 与 `功能归档.md`；检查 `architecture/功能实现索引.md` 是否有该功能行；核对 §3.1 实际影响；有产品 UI 影响时检查相应 UI 验收证据。
- `API-` 在 `architecture/接口文档.md` 中查找；`TBL-` 在 `architecture/数据库表.md` 中查找；`CLS-` 在功能设计中查找。
- 只报告缺口，不判断语义是否正确，也不判断测试准则/辅助方法是否选对；后者由 `references/test-criteria.md` 与阶段门禁负责。

因此，ID 与「覆盖:」引用必须逐字一致；不要在 ID 中插入空格或改写大小写。

## 示例

```markdown
### REQ-auth-01 登录

- 输入：用户名、密码
- 输出：登录结果、角色权限
- 验收：AC-auth-01

### AC-auth-01 登录成功

- Given 已注册用户
- When 提交正确用户名与密码
- Then 返回登录成功与角色权限

| 用例 | 层级 | 覆盖 | 设计依据 | 步骤 | 期望 | 证据 |
|---|---|---|---|---|---|---|
| TC-auth-I-01 | I | AC-auth-01 | ISP：特征→块→单一选择 | POST /api/auth/login | 200 且返回 token | 测试报告 §2 |
```

跨功能引用：

```markdown
### AC-shared-01 所有写操作需要登录

覆盖: REQ-order-01, REQ-profile-01
```
