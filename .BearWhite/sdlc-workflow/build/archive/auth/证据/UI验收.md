# 登录与改密 UI 验收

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

**使用与复用**　按[组件登记表](../../../../../../docs/ui-assets.md)核对项目组件、父路由与嵌套模板。本功能涉及 1 个项目组件、5 种库控件。

| 组件 | 直接使用位置 | 复用方式与原因 | 规范 |
|---|---|---|---|
| [AuthShell](../../../../../../repair-web/src/components/auth/AuthShell.vue) | [LoginView.vue](../../../../../../repair-web/src/views/auth/LoginView.vue)、[ChangePasswordView.vue](../../../../../../repair-web/src/views/auth/ChangePasswordView.vue) | 扩展复用。共用品牌、表单容器及插槽。只在登录分支显示校园插画，改密沿用原布局。 | [待收录](../../../../../../docs/pending-specs/AuthShell.md) |

**组件库使用**　按直接渲染的模板列出。同一控件在一个模板内使用多次只列一次。

| 使用模板 | Element Plus | @iconify/vue |
|---|---|---|
| [LoginView.vue](../../../../../../repair-web/src/views/auth/LoginView.vue) | ElButton、ElForm、ElFormItem、ElInput | Icon |
| [ChangePasswordView.vue](../../../../../../repair-web/src/views/auth/ChangePasswordView.vue) | ElButton、ElForm、ElFormItem、ElInput | Icon |

**待收录**　AuthShell 的候选规范均保留在 docs/pending-specs/。本轮边界修复复用现有控件，无其他新增候选。

**回归结果**　登录页日夜校园插画与移动叠放布局已确认。改密保留原品牌布局，校验和错误提示可见。 组件登记和静态引用检查通过。完整用例、测量和自动化输出见 [UI验收.json](UI验收.json) 的 pages、automation 和 reuse。

### 弹窗背景宽度定向复测

- 滚动锁覆盖限定于管理端；登录和改密以 1440 / 768 / 390 px 复测通过。原登录设计确认不变。
- [本轮浏览器证据](modal-width-20261219-browser.json) · [自动化与缺陷复现结论](../../../../evidence/ui/modal-width-20261219.json)

### 组织与楼栋定向回归（2026-12-19）

- 用户档案增量未改变本功能的业务交互，已用现有三档浏览器回归重新确认。
- [本轮浏览器证据](profile-catalogs-20261219-browser.json)

## 独立导入页改动影响复验

- 共享布局、组件登记和采集脚本同步后重跑本功能浏览器场景；见[本轮证据](import-history-redesign-final-20261219-browser.json)。

## progress 共享入口复核
仅工单子路由、用户布局、回执和资产登记有增量。保留原验收范围和截图。已检查角色守卫单测、用户端四档页面、管理分类入口和用户管理布局回归。未重跑真实登录写操作。
