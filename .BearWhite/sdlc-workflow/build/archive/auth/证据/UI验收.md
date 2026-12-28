# 登录与改密 UI 验收

**现行状态：P1 共享通知改动后的历史技术复验 PASS。** 本文旧日期、用户原确认和验收结论均仅为历史记录；不代表用户已接受本轮版本。

2026-12-19 技术复验 **PASS**。登录页日夜校园插画与移动叠放布局已确认。改密保留原品牌布局，校验和错误提示可见。

1440、768、390px 下原问题对应状态的最低边界对比度为 /login 7.58∶1、/change-password 4.07∶1，均达到 3∶1。修复前的测量保留在 [结构化记录](UI验收.json) 的 issues 中。默认输入边框使用明暗主题令牌，成功态使用成功前景色。

[Edge 交互与测量](ui-recheck-browser.json)共 36 张截图，未发现页面横向溢出或未解析的描述引用。采用本地模拟接口，未扩展历史用户验收或 B5 范围。

[登录设计确认](登录设计确认.md) · [日夜及横屏补充证据](login-campus-20261219-browser.json)

<details>
<summary>插画素材与生成提示词</summary>

使用内置 imagegen 生成日景，再以日景为输入生成同构图夜景，按原尺寸转为 WebP。素材为虚构校园，无特定学校指向。

**[日景](../../../../../../repair-web/src/assets/campus-day.webp)**

> Original full bleed 4:5 vertical campus landscape illustration for a university maintenance website. Art only, no text, no logo, no UI. Top 40 percent entirely empty light pale blue sky. Bottom 60 percent a Chinese university red brick and ivory clock tower with cobalt roof center, airy colonnaded academic building, swifts, fluffy clouds, lush jade trees, lamp posts, winding path with tiny university students, parked bicycle, blue dappled shadows, little orange flowers. Fresh sunny morning in spring. Sophisticated Japanese travel poster, refined stylized digital vector art with crisp shapes, soft gradients, light and bright cornflower blues, turquoise and warm terracotta. No grain, no outlines, no numerals.

**[夜景](../../../../../../repair-web/src/assets/campus-night.webp)**

> Create a nighttime dark mode variant of this exact campus illustration. Keep identical portrait dimensions, precise composition, geometry of architecture, framing, trees, bicycle, people and style. Change only the time of day to a deep rich navy-blue evening, subtle stars, a lighter cobalt glow low behind the tower. Soft warm amber lamplight from the lanterns and from a few lit windows, gentle pools of light on the pathway. Peaceful atmosphere. Delicate detail and legible silhouettes in shadows. Top 35% must stay empty dark navy sky for white website text later, no clouds or moon up top. No typography, no UI, no text, no logo.

</details>

## 组件验收

### V15 当前实际渲染关系

下列为当前路由与控件 AST 频项，原历史验收意见保留。

- AuthShell 扩展复用 docs/pending-specs/AuthShell.md: repair-web/src/views/auth/LoginView.vue, repair-web/src/views/auth/ChangePasswordView.vue
- PasswordForm 直接复用 docs/pending-specs/PasswordForm.md: repair-web/src/views/auth/ChangePasswordView.vue

- LoginView.vue: Icon, ElButton, ElForm, ElFormItem, ElInput
- ChangePasswordView.vue: Icon
- PasswordForm.vue: Icon, ElButton, ElForm, ElFormItem, ElInput


当前真实230条AST引用核对，候选规范待收录；原用户验收不改，实际回归及旧报告见本次V14局部证据。

| 组件 | 实际使用 | 处理 | 规范 | 回归 |
| --- | --- | --- | --- | --- |
| AuthShell | repair-web/src/views/auth/LoginView.vue；repair-web/src/views/auth/ChangePasswordView.vue | 扩展复用：共用品牌、表单容器及插槽。只在登录分支显示校园插画，改密沿用原布局。 | docs/pending-specs/AuthShell.md | 最新实际渲染及回归证据 |

### 直接使用的库控件

- LoginView.vue：Icon、ElButton、ElForm、ElFormItem、ElInput。
- ChangePasswordView.vue：Icon、ElButton、ElForm、ElFormItem、ElInput。

### V17 工单增量共享复用回归（技术复拍）

- 复拍原状态/视口 36 张；实际全量 Playwright、前端门及静态复用证据见 [复拍索引](../../dispatch/证据/V17-B3-历史专项复拍/复拍索引.json)。历史用户确认保留，不冒充新签收。
- 待收录/回归：原页面真实共享组件与候选规范逐项核对，新增操作组件按能力控制，不新增伪入口。
- `AuthShell`：扩展复用；规范 `docs/pending-specs/AuthShell.md`。
- `PasswordForm`：直接复用；规范 `docs/pending-specs/PasswordForm.md`。
- `LoginView.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElForm, element-plus:ElFormItem, element-plus:ElInput。
- `ChangePasswordView.vue`：@iconify/vue:Icon。
- `PasswordForm.vue`：@iconify/vue:Icon, element-plus:ElButton, element-plus:ElForm, element-plus:ElFormItem, element-plus:ElInput。


## 独立导入页改动影响复验

- 共享布局、组件登记和采集脚本同步后重跑本功能浏览器场景；见[本轮证据](import-history-redesign-final-20261219-browser.json)。

## progress 共享入口复核
仅工单子路由、用户布局、回执和资产登记有增量。保留原验收范围和截图。已检查角色守卫单测、用户端四档页面、管理分类入口和用户管理布局回归。未重跑真实登录写操作。


## 自动派单路由影响复测

保留原视觉验收；新增路由与共享侧栏变更后的 [三档入口复测](../../dispatch/证据/路由复测.json) 和 [自动化记录](../../dispatch/证据/验证记录.json)。未扩大原功能范围。


## 2026-12-26 Python 非 UI 变更回归

仅续验 .github/workflows/ci.yml 的非 UI 指纹。当前前端样式、单测、构建、Token 和复用检查通过；mock 浏览器 36 张新截图，代表截图同源对照见 .BearWhite/sdlc-workflow/build/archive/dispatch/证据/Python工程质量/ui-recheck.json。原用户确认、历史页面及组件验收结论保留，无新的用户视觉确认，本次未改 UI 源码或访问真实后台。

## 2026-12-27 历史页面专项复验

隔离 Edge 使用本地合成夹具，在 1440、768、390px 复跑登录和首次修改密码。12 个任务全部通过，留存 36 张截图及 12 条交互记录。截图哈希已核验，测量页宽未超视口，报告采样的控件边界最低为 4.07∶1。抽看 390px 默认登录页，表单、输入说明与主按钮均可见。静态复用通过，当前源指纹仍有差异，历史用户确认沿用其原有范围。

[合成浏览器报告](历史复验-dispatch-P0-20261227.json)

## 2026-12-27 P0 历史门禁快照

认证工作区三档登录和改密，覆盖必填、错误、禁用、加载与键盘焦点。抽看 390px 登录首屏，品牌、两个输入框和主按钮完整。 当前机器复验状态为 **PASS**；既有设计确认范围不变，不代表用户已验收当前快照。 三档 1440/768/390，共 36 张纳入结构化快照。使用隔离模拟响应，未连接业务数据库。

[本轮浏览器、静态检查与组件复用核对](P0历史快照-核对.json)。沿用原「组件验收」的组件、库控件和方案，不新增组件或规范；当前源码直接引用检查为 208 条渲染关系、6 份组件记录通过。


## P1 通知共享入口历史技术回归

现技术 PASS，源指纹与新实拍已重核；历史确认范围保留在 [逐字节变更前报告](P1通知接入前-UI验收.json)、[原文](P1通知接入前-UI验收.md)。本次不是用户对 P1 的新接受。详见 [技术核对](P1历史技术复验.json)。


## P1 V12 删除已读增量：历史页面兼容复验

旧版技术验收原文件已逐字保留为 [V12前JSON](P1-V12前-UI验收.json) 与 [原文](P1-V12前-UI验收.md)。现行技术 PASS 仅覆盖隔离V11无删除能力、V10原模态和关联历史回归。受影响视觉状态同夹具重拍，其余经源边界与实测验证复用原图，原用户确认不扩大、不代签。详见 [完整影响和复验核对](P1-V12历史兼容复验.json)。


## P1 维修工统一控制台历史复验

旧技术报告逐字保留：[原JSON](P1-worker-shell前-UI验收.json)、[原文](P1-worker-shell前-UI验收.md)。现行六模块独立真实隔离浏览器、共享角色菜单和新旧通知行为技术PASS，受影响状态真实重拍，历史用户确认不扩大。详见[复验核对](P1-worker-shell历史技术复验.json)。


## P2 工单内沟通旧 V12 兼容复验

旧版[结构化报告](P2工单沟通前-UI验收.json)、[原文](P2工单沟通前-UI验收.md)逐字保存；新实际共享组件结构、旧V12聊天能力缺失且伪造深链不显示/调用聊天，原通知与险情业务不变。实际浏览器、组件AST、截图与指纹复核见[兼容复验](P2工单沟通历史兼容复验.json)，既有用户验收范围保留，不替代P2个人验收。

## V14 局部技术复验

当前真实组件关系230。原本人确认与旧全部证据保留。仅共有登记变化，页面源码/实际关系无本轮业务变化；保持原截图和技术签收，不冒充重新验收。 证据：.BearWhite/sdlc-workflow/build/archive/notification/证据/V14维修完成证据与任务栏/前端对照结论.md；原报告快照：.BearWhite/sdlc-workflow/build/archive/notification/证据/V14维修完成证据与任务栏/历史原报告/auth。

## 任务分组与双端进度历史技术复验

本轮在专用模拟前端复验本功能既有入口。 原用户确认范围保留。见[隔离浏览器专项](../../../notification/证据/任务分组与双端进度/历史受影响浏览器专项.json)及[同状态实拍清单](../../../notification/证据/任务分组与双端进度/历史重拍清单.json)。

### V15 个人中心公共布局定向复验（2026-12-28）

- 使用实际 Chromium 浏览器驱动当前 Vite 静态页面，业务请求由测试夹具接管，禁止转发 API/WebSocket；未启动独立完整应用，也未访问真实业务数据。
- 同路由、同状态、同宽度重拍 36 个截图引用；其余 0 个既有引用按原版本保留，未将旧图声明为本轮实拍。原用户确认及验收意见不变。
- 当前源文件变化、截图哈希和本轮浏览器实测结果见 [V15 历史复验证据](V15历史同状态复验.json)。这是技术回归，不是用户验收签字。

### 2026-12-28 复用检查器回归

本次仅更新 scripts/check-ui-reuse.test.mjs 的 RouterView 插槽反例。反例先验证出口已移除，再验证检查器拒绝该样本。17 项测试全部通过。页面、截图与原用户验收范围保持不变。

### PR #12 测试维护

首登改密测试从桌面账号菜单退出，保留新密码登录和旧密码拒绝断言。仅调整测试，页面与本人验收范围不变。执行结果见 [PR 检查](https://github.com/BearWhite666/repair-system/pull/12/checks)。
