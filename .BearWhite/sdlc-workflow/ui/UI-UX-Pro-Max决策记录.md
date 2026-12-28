# UI-UX-Pro-Max 决策记录

> 本文件是 ui-ux-pro-max 在校园报修平台的全部查询与采纳决策，只追加、不改写历史。格式与降级规则见 sdlc-workflow skill 的 `references/ui-engineering/pro-max.md`。其他文档只引用本文件，不复制结论。

## 2026-12-07 · UI 阶段 1 · 风格与设计体系（历史补录）

- 查询: 历史会话未留查询命令；`design.md` 头部记录来源为 ui-ux-pro-max（Minimalism & Swiss Style + Data-Dense Dashboard + SaaS Blue-White 色板 + Noto Sans SC）。
- 候选: Minimalism & Swiss Style；Data-Dense Dashboard；SaaS Blue-White 色板；Noto Sans SC。
- 决策: 采纳。
- 理由: 校园报修同时面向学生、维修工与管理员，需要低装饰、清晰层级、较高信息密度；蓝白配色贴近校园服务，中文正文字体用 Noto Sans SC。
- 落点: `ui/design.md` §1–§4、§8–§10。

## 2026-12-16 · Build · auth 页面视觉门（设计体系复核）

- 查询: `python scripts/search.py "campus repair platform blue white dashboard" --design-system -p "校园报修平台" -f markdown`
- 候选:
  - Pattern: Hero + Testimonials + CTA；
  - Style: Minimalism & Swiss Style（Light/Dark 支持）；
  - Colors: 深色底 + 靛蓝强调（`#475569` / `#4338CA` / `#0F172A`）；
  - Typography: Fira Code + Fira Sans；
  - Anti-patterns: excessive decoration、pure white backgrounds。
- 决策: 部分采纳。
  - 采纳 Minimalism & Swiss Style、anti-patterns、清晰层级与低装饰；
  - 不采纳 Hero + Testimonials + CTA（本项目是工具型应用，不是营销落地页）；
  - 不采纳深色底与靛蓝主色（与已确认的蓝白色板冲突，保留 `#2563EB` 主色与 Light 默认）；
  - 部分采纳字体：Fira Code 只用于工单号/数字，正文保留 Noto Sans SC。
- 理由: 保持 2026-12-07 已确认的蓝白双主题与中文正文可读性；Pro Max 的风格与反模式建议用于校验，不覆盖既有设计体系。
- 落点: `ui/design.md` §1–§4；登录/改密页面合同见 `build/auth/功能设计.md` §3.1。

## 2026-12-16 · Build · auth 页面交互与可访问性

- 查询: `python scripts/search.py "login form error state keyboard focus" --domain ux`
- 候选:
  - Compact Control Semantics：交互控件用原生 role / 可访问名称 / 可见焦点；
  - Focus States：所有交互控件有可见焦点环；
  - Focus Not Obscured：焦点不被固定元素遮挡。
- 决策: 采纳。
- 理由: 登录与改密是键盘高频路径；现有 Element Plus 表单 + `role="alert"` 错误条与 `--bx-shadow-focus` 焦点环符合建议。
- 落点: `build/auth/功能设计.md` §3.1 页面合同；实现见 `LoginView.vue`、`ChangePasswordView.vue`、`AuthShell.vue`。

## 2026-12-16 · Build · auth 页面响应式与固定定位

- 查询: `python scripts/search.py "mobile form fixed action bar responsive" --domain ux`
- 候选:
  - Mobile First：默认移动样式，再向上加断点；
  - Fixed Positioning：固定元素要考虑安全区与其他固定元素；
  - Viewport Meta：设置 `width=device-width, initial-scale=1`。
- 决策: 采纳。
- 理由: 登录/改密页在 390px 采用顶部品牌条 + 单列卡片，无固定底栏；断点从移动优先向上覆盖 768/1440。
- 落点: `ui/design.md` §9.1；`build/auth/功能设计.md` §3.1。

## 2026-12-16 · Build · Vue 实现复核

- 查询: `python scripts/search.py "form validation error state focus" --stack vue`
- 候选:
  - VeeValidate / FormKit 处理复杂表单；
  - `onMounted` 后再访问 DOM；
  - Pinia 管理全局状态。
- 决策: 部分采纳。
  - 不引入 VeeValidate/FormKit：项目已用 Element Plus `FormRules`，再引入会重复；
  - 采纳 `onMounted` 访问 DOM 与 Pinia（项目已用 Pinia）。
- 理由: 不新增依赖，保持现有表单校验与状态管理；Pro Max 建议与项目现状冲突时以项目现状为准并记录。
- 落点: `repair-web/src/stores/auth.ts`、`LoginView.vue`、`ChangePasswordView.vue`；不在本轮改代码。

## 2026-12-17 · B1 · category 分类管理

以下为功能设计草稿的采纳建议，随 §3.1 一起评审。沿用现有设计体系，查询以本地 ui-ux-pro-max 技能目录为起点。

### category-vue

- 查询为 `python scripts/search.py "admin editable list keys" --stack vue`，首查无结果，改查 `python scripts/search.py "v-for unique key" --stack vue`。
- 候选为 Vue Templates 的 Use key with v-for。
- 建议采纳。修改排序值或删除会改变行下标，以分类 ID 标识行、编辑对象和请求中的操作，避免提交中状态移到另一行。
- 落点为 `build/archive/category/功能设计.md` §3.1 列表与行操作。

### category-table

- 查询为 `python scripts/search.py "mobile data table scrolling" --domain ux`。
- 候选为 Table Handling、Horizontal Scroll、Bulk Actions。
- 建议部分采纳。按 `design.md` §9.1 只让表格容器横向滚动，优先呈现分类名和状态。每次仅编辑或确认一个分类，批量操作超出本功能范围。
- 落点为 `build/archive/category/功能设计.md` §3.1 断点与滚动区。

### category-focus

- 查询为 `python scripts/search.py "modal dialog keyboard focus" --domain ux`。
- 候选为 Focus States、Focus Not Obscured（Minimum、Enhanced）。
- 建议采纳。固定顶栏与弹窗底部按钮可能遮住键盘焦点，复用项目焦点环，滚动时保持当前控件可见，关闭后恢复焦点。
- 落点为 `build/archive/category/功能设计.md` §3.1 键盘交互与视觉验证。

### category-errors

- 查询为 `python scripts/search.py "error summary validation" --domain ux`。
- 候选为 Focusable Error Summary、Error Messages、Error Placement。
- 建议采纳。重名和格式错误都需要定位到字段。提交失败时将焦点移至可跳转的错误摘要，字段下方保留关联说明，读屏能获取错误。失焦校验不抢焦点。
- 落点为 `build/archive/category/功能设计.md` §3.1 新增与编辑。


## 2026-12-17 · B2/B3 · category 实施复核

- 再次查询 `v-for unique key --stack vue`，命中 Templates / Use key with v-for。采纳，列表以分类字符串 ID 为 row-key。
- 视觉门查询 `modal dialog keyboard focus --domain ux`，命中 Focus States、Focus Not Obscured。采纳，使用项目焦点环与 Element Plus 对话框焦点约束，删除确认优先聚焦取消。
- 沿用 category-vue、category-focus 设计记录，未新增 UI 依赖。三档表格仅容器横滚，与功能设计 §3.1 和 design.md §9.1 一致。


## 2026-12-18 · 角色入口与未开放状态

- 查询 `navigation guards router --stack vue`，命中 Use navigation guards、Use useRouter and useRoute。采纳，在全局 beforeEach 统一恢复身份、权限检查与分流，入口函数集中在 router/landing.ts。
- 查询 `empty state next action --domain ux`，命中 Empty States、Active State、Deep Linking。采纳，真实业务未开放的角色入口说明状态并保留退出操作，已有管理员业务直接呈现，不再展示登录成功中转页。
- 沿用项目 Element Plus、Iconify、Tailwind 和 Token，未新增设计体系。页面合同见分类功能设计 §3.1.1。

## 2026-12-18 · B1 · users 导入报修人

- UX 查询：`file upload validation --domain ux`，命中 Inline Validation、Content Jumping、Focusable Error Summary。建议采纳稳定的结果容器和可聚焦的错误摘要；上传文件不像文本框，没有逐键校验，改为选择后提示、提交后显示权威行错误。
- Vue 查询：`file upload form --stack vue` 无匹配；改查 `forms validation --stack vue`，命中表单校验库及 v-model 修饰符。未采纳新增校验库；页面只有单文件选择，使用现有 Element Plus 状态，CSV 由服务端校验。不使用数字修饰符处理学工号，避免前导零丢失。
- 落点：`build/archive/users/功能设计.md` §3.1；B1 草稿待审阅，B2/B3 实施和审查另行记录。
- B1 修订：`long running progress feedback --domain ux` 命中 Progress Indicators；采纳后台处理进度，区分上传与导入，进度以已处理/实际总数显示，管理员刷新后仍可查询任务。

## 2026-12-18 · B1 · users 完整用户管理

- `destructive confirmation dialog --domain ux` 命中确认对话框和操作反馈。采用明确目标及后果的启停/重置确认、默认焦点在取消、完成后可感知反馈；不为日常筛选增加确认。
- `list rendering pagination --stack vue` 命中稳定 key 与列表 memo 建议。采用账户 ID 作为 row-key；不预先加 v-memo，优先用后端分页，实测性能后再决定。
- 页面合同见 `build/archive/users/功能设计.md` §3.1；B1 待审阅，不代表视觉门通过。

## 2026-12-18 · B1 · 学号/工号登录

- `accessible authentication field labels --domain ux` 命中 Accessible Authentication 与 Error Placement；采用可见「学号 / 工号」标签、允许粘贴和密码管理器、格式错误与输入关联，认证失败不提示账号是否存在。保留现有布局与组件。见 `build/archive/users/功能设计.md` §2.2；B1 待审阅。

## 2026-12-18 · B1 · 学号/工号自动生成

- `read only field form guidance --domain ux` 命中 Error Placement、Submit Feedback。建号表单不提供可编辑编号栏，提示保存后生成；年份与组织错误放在对应字段下，保存成功显示可复制的编号，不只用颜色反馈。见 `build/archive/users/功能设计.md` §2.3/§3.1，待审阅。

## 2026-12-18 · users 实现与响应式复核

- `v-for unique key --stack vue`：列表用稳定账户 ID，导入行用原文件行号。`dialog keyboard focus not obscured --domain ux`：拆分表单滚动区和固定操作区域；窄屏固定显示操作入口，失败行过滤后直接呈现原因。三档 Playwright 证据见 `build/archive/users/证据/UI验收.md`。

## 2026-12-18 · B3 · users 首轮视觉问题修复

- 查询：`responsive data tables mobile row hierarchy --domain ux`，命中 Table Handling 和 Touch Friendly。选择合并关联字段：姓名与学工号同列，启用状态、角色与用户名同列，390 px 首屏无需左右滑动即可找到账户并操作；手机端操作按钮增至 44 px 触控高度。
- 取舍：保留用户确认的常驻侧栏；390 px 常驻图标条，完整导航用抽屉展开。失败详情表让错误原因在可见列换行，而不是要求先横向滚动。用项目 §8.12 的 Token 渲染 CSV 拖放面板，保留浏览器原生文件选择与键盘可达性。

## 2026-12-18 · B3 定向补验 · 键盘与状态

- 查询 `python <ui-ux-pro-max>/scripts/search.py "keyboard focus modal" --domain ux`，返回 Focus States、Focus Not Obscured Enhanced、Focus Not Obscured Minimum。采纳可见焦点和遮挡检查，不将 Enhanced 的完整可见目标混写成 AA 要求。
- 查询 `python <ui-ux-pro-max>/scripts/search.py "loading empty error" --domain ux`，返回 Error Messages、Empty States、Error Placement。采纳可区分状态、role=alert 和按状态关联字段错误。
- 查询 `python <ui-ux-pro-max>/scripts/search.py "form validation accessibility" --stack vue`，返回校验库、语义元素、动态 ARIA。采纳语义和动态 ARIA，继续使用既有 Element Plus 校验，不增加第二套表单库。
- 本轮保持既有风格、配色、字体与图标方案。为现有 @iconify/vue 注册按需打包的 Phosphor 数据，修复运行时远程请求导致图标缺失的问题。未改变全局边框 Token，非文本对比度作为 P2 明示。
- 落点为三个功能 §3.1、各功能证据/UI验收.json、.BearWhite/sdlc-workflow/evidence/ui/ui-control-measurements.json。

## 2026-12-18 · sdlc:ui · v2 桌面风格

- 查询: `campus maintenance admin dashboard apple light dark --design-system`、`enterprise data table dashboard --design-system`
- 候选: Glassmorphism、Real-Time / Operations Landing、Data-Dense Dashboard
- 决策: 部分采纳
- 理由: 已确认的管理端保留侧栏与遮罩模糊、紧凑表内操作。营销页结构和全屏玻璃背景会影响表格阅读，保留用户选定的蓝色和明暗基调。
- 落点: ui/design.md §2、§6–9

## 2026-12-18 · sdlc:ui · v2 键盘与动效

- 查询: `keyboard focus contrast reduced motion --domain ux -n 3`
- 候选: Reduced Motion、Focus Appearance、Focus States
- 决策: 采纳
- 理由: 保证弹窗与浮层焦点可见，减少动态效果时保留切换结果。2px 焦点环为项目设计选择。
- 落点: ui/design.md §6–8、§10

## 2026-12-19 · auth 登录页独立维护 · 插画与表单

- 查询 `"responsive images web" --domain ux -n 2`。命中 Image Scaling、Horizontal Scroll。采纳容器内缩放与横向溢出检查。装饰图随主题选取，窄屏限高并裁切，品牌名保留为可读文字。
- 查询 `"accessible authentication" --domain ux -n 2`。命中 Accessible Authentication、ARIA Labels。保留粘贴、密码管理器、可见标签与错误关联，装饰图标对辅助技术隐藏。未引入新的认证方式。
- 查询 `"form input binding" --stack vue -n 2`。命中 v-model 和校验库建议。保留 v-model 与当前 Element Plus 校验，两字段登录表单无需额外校验库。
- 视觉方向依据用户对留白与表现力的反馈以及既有品牌蓝，由本次设计选用校园日夜场景，待用户确认。落点为 `build/archive/auth/功能设计.md` §3.1 的登录页维护增量。

### report-B1 · 2026-12-19

search.py “form validation file upload” --domain ux -n 2 采纳常驻标签和提交中、成功、失败反馈。search.py “form reactive validation” --stack vue -n 1 建议集中表单校验，沿用 Element Plus ElForm 规则，不再引入 VeeValidate 或 FormKit。

### report-B2 · 2026-12-19

沿用本轮 vue 栈 form reactive validation 查询。ReportView 采用 ElForm 规则集中校验，提交时定位首错。上传校验函数单独覆盖大小与格式边界。

### report 视觉返工（提案）

查询 form grouping error recovery --domain ux -n 2。采纳 Error Recovery 和 Error Messages，目录加载失败在相应分组中以可朗读中文提示并提供重试。详见 build/report/改版对照/方案.md。

### 用户端首页 A · 校园服务门户提案

查询 mobile bottom navigation --domain ux -n 1，采纳后续实现保留返回历史。首页提案仅静态展示，复用 campus-day.webp、项目 Token 与 @iconify/vue。

### progress-B1 我的工单
filter list navigation --stack vue -n 1 返回 v-memo。每页仅 10 条，暂不采用以免遗漏状态更新。filter empty state --domain ux -n 1 采纳空态引导，区分首次报修和清除筛选。


## 2026-12-20 · Build · 自动派单设计

<a id="dispatch-b1"></a>

- 查询（已执行）：`python search.py "Vue responsive admin data table dialog keyboard focus" --stack vue -n 4`；`python search.py "operational admin data table status empty states confirmation inline feedback mobile" --domain ux -n 4`。
- 采纳：Vue SFC 与行为测试；沿用现有弹窗焦点管理；窄屏表格局部滚动；无候选提供解决路径；提交中、成功、失败均有反馈。
- 不改变：沿用已验收管理壳与现有语义 Token，不另起视觉体系。页面合同见 `build/archive/dispatch/功能设计.md` §3.1；本记录不代表视觉验收。

## dispatch 险情处理前端增量（待确认）

2026-12-20。Vue 栈 form validation 查询建议统一校验，沿用现有 Element Plus 表单和校验规则，不增表单依赖。UX 域 destructive confirmation 查询采纳高影响操作前说明结果并二次确认，纠正、结案与解除冻结须展示工单、理由及影响。适用报修页、我的工单、管理员与值班审核页。

险情页面对照稿已确认。沿用 Element Plus 校验与带理由的影响说明，使用登录身份隔离操作。切换演练结果由测试故障分类决定，避免客户端提交分流结论。

## dispatch · 第四步正式险情 P4（2026-12-26）

- 执行本地 UI UX Pro Max 查询：schedule management admin dashboard（design-system），form validation error summary（UX：Focusable Error Summary、Error Messages、Submit Feedback），forms（Vue：现有表单验证组件与 v-model）；responsive form accessibility 的 Vue 查询无匹配后重试。
- 采纳可见焦点、错误公告/失败保留输入、提交反馈、隐藏页面停止轮询、标签文字状态与移动断点。设计系统查询返回的玻璃风格、色板、外部字体不采用；用户已确认沿用现有用户管理布局与 Token。
- 排班页面直接渲染 AdminDirectoryLayout、DirectorySelect、AdminDialogHeading 和同一 directory.css；险情详情直接渲染 AdminPage、DirectorySelect、AdminDialogHeading、DispatchNotices。原模拟页独立保留，正式页不含模拟按钮。无新增通用组件候选，实际组件登记见 docs/ui-assets.md。
- 需以正式能力夹具、1440/768/390/320 截图和隔离后端验证，当前不视作用户视觉确认。

## 维修完成联合险情处理（2026-12-26）
已执行 ui-ux-pro-max UX 查询「confirmation radio irreversible action mobile」；反馈要求成功动作可见，确认弹窗防止误操作。采用既有任务卡、Element Plus 确认弹窗和两项单选，无默认危险结论；未消除提示原工单跟踪；确认后任务状态立即刷新。保留现有色板、Token和320移动布局，不增组件库。


### 核查工作台

查询 master detail list navigation（ux），采纳 Keyboard Navigation，交互采用原生按钮和视觉顺序焦点。responsive master detail、responsive rendering（vue）均无匹配，采用批准的桌面原型及既有移动深链。

## 处理记录时间轴（2026-12-26）
UX 查询「responsive timeline consistent alignment long labels whitespace」；采用避免溢出、保持长内容可读，拒绝关键信息时间省略号截断，使用共享网格及自然换行，保留现有组件和Token。

## 调度双卡空状态（2026-12-27）
执行UX查询「empty state icon centered title consistency」；采用 Empty States 的清晰信息与必要恢复动作、Deep Linking 保持原深链。抽取正式险情已确认式样的统一图标和标题，普通无数据不增加多段说明；筛选无结果保留恢复动作，加载/异常不伪装为空。

## 最近派单记录紧凑列表（2026-12-27）
执行 UX 查询「data table progressive disclosure responsive compact rows」。采纳 Table Handling 的手机友好卡式布局，不使用必须横向滚动的宽表；这是只读历史，不采用不适用的批量编辑建议。桌面复用目录表格样式、头像和标签，手机同一表格响应式排版，展开匹配依据按用户已确认原型执行。

## 2026-12-27 · notification B1 已确认/B2 实施

- UX 查询「notification dialog keyboard focus」：Focus States 与 Focus Not Obscured，采纳模态焦点可见、滚动可达及关闭恢复；不采纳“通过去掉 outline 隐藏聚焦”，也不把增强 AAA 指南宣称为既有 AA 门槛。用项目原 focus-visible Token，不恢复用户反感的下划线。
- Vue stack 查询「shared notification state」：采纳现有 Vue + Pinia 单例状态/会话清理；不换 Vuex，不另补状态框架。
- 原型 [通知中心](../build/archive/dispatch/证据/P0原型参考/通知中心.png)，共享 el-dialog/AdminDialogHeading/NoticeList。三端相同入口，完整通知列表、不恢复空导入分区和末尾链接；新抽离组件仅经真实使用及验收后登记资产。
- 用户 18:48:51 +08 确认设计；布局冻结详见 [B1 实施基线 §3.1](../build/archive/notification/B1原始实施基线.md)，本记录不是视觉通过证明。

### 2026-12-27 任务分组与双端进度
UX 查询 `progress steps accessible color labels mobile`（2 条）及 `workflow step progress indicator`（3 条）。采用 Progress Indicators、ARIA Labels 与 Focus States。沿用险情处理页点线和项目 Token，阶段文字与 aria-current 标明当前状态，保留列表键盘焦点，图标仅作辅助。

### 报修人紧急入口
UX 查询 `secondary action contrast touch target`，采纳 Touch Target Size 的平台区分建议。沿用项目 ElButton link，手机最小高度 44px、桌面 32px，Iconify 警示图标配文字，限制提示保留在操作弹窗。

## task B1 工单管理（2026-12-28）

- search.py "table dialog focus keyboard feedback" --domain ux -n 2。采纳 Focus States 和 Focus Not Obscured，审批对话框保持可见焦点，关闭后回到触发项，分页栏不得遮挡键盘焦点。
- search.py "list key form state" --stack vue -n 2。采纳稳定行键，工单与申请分别按自身 ID 定位，筛选翻页后清空旧选择，不以行号绑定审批对象。沿用已确认目录样式。

### task 第二版（2026-12-28）

search.py "data table drill down status color" --domain ux -n 2：采纳 Color Only 的文本标识，窄屏按 Table Handling 将次要列收进详情，无需横滚。search.py "computed filter list" --stack vue -n 1：采用 computed 先过滤再渲染，避免同一行同时使用 v-if 和 v-for。

### task 调度安排第一版
- search.py "confirmation feedback action" --domain ux -n 2：采用确认对话框明确目标人与后果，处理完毕短消息提示。
- search.py "form submit state" --stack vue -n 1 未返回可采纳项。补查 "computed filter list" --stack vue -n 1，队列使用 computed 过滤后渲染。

### task B2 实施（2026-12-28）

- search.py "stable key route query validation async state" --stack vue -n 2，采纳 Use key with v-for：列表以工单和申请各自 ID 作为稳定键；不引入新表单库。目录返回仅传筛选键，办理时重新读取同一目标。审批与改派复用原调度样式，两个操作界面为各页面专属。
