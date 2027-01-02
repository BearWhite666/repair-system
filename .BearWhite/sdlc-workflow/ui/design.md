# 校园报修平台设计体系 v2.0

2026-12-18 · [交互基准](baseline/account.html) · [浅色](baseline/light.png) · [深色](baseline/dark.png) · [设计决策](UI-UX-Pro-Max决策记录.md)

管理端采用 Apple 风格的桌面工具布局。先让人看清当前所在位置、正在处理的对象和下一步操作。蓝色引导操作，彩色头像帮助辨认人员，表格与表单保持安静。高光集中在品牌标志和头像，模糊只用于导航背景和模态遮罩。

| 视觉特征 | 识别标准 | 来源 |
|---|---|---|
| 色彩与材质 | 浅灰画布、白色内容面、蓝紫侧栏光晕，深色下用明度区分层级 | 已确认原型 |
| 字体与密度 | 系统字体，大标题与紧凑工具栏形成层次，姓名与编号分行 | 已确认原型 |
| 形状与留白 | 页面主按钮为胶囊，表内操作合成一组，弹窗内外圆角有级差 | 已确认原型 |
| 动效 | 日月沿圆弧交替，下拉与弹窗短距离进入，切换状态不改变控件大小 | 已确认原型 |
| 键盘与低动态效果 | 焦点可见，减少动态效果时直接呈现终态 | Pro Max 建议与项目约束 |
| 移动端与未展示组件 | 延续原有断点、触控和业务组件约束，沿用新版色彩及间距 | 项目既有规则，视觉延展为推断 |

## 1. Design Token 总览

本文定义设计目标。原型用于核对视觉与交互，原型里的模拟数据、权限、文件格式和固定最小宽度不进入产品约定。页面结构与功能例外写入对应功能设计 §3.1。

- **基础层**定义色阶、尺寸、字重和时长。单位为 CSS px，时间为 ms。
- **语义层**使用 `--bx-` 前缀。下表省略前缀，例如 `color-surface` 对应 `var(--bx-color-surface)`。组件按用途取值，禁止在页面复制色值或原型选择器。
- **主题层**在根节点统一切换 `data-theme`、`dark` 类和 `color-scheme`。浮层、遮罩、滚动条和挂到 body 的菜单同步换色。显式偏好优先，未设置时跟随系统。
- **落地边界**：[tokens.css](../../../repair-web/src/styles/tokens.css) 提供运行时变量，[Tailwind](../../../repair-web/tailwind.config.ts) 与 Element Plus 消费同一语义。主题变量由根节点切换，禁止把未定义变量直接用于页面。保留既有基础色阶供语义层使用。

## 2. 色彩体系

### 2.1 品牌与表面

| 语义 | 浅色 | 深色 | 用途 |
|---|---|---|---|
| color-primary | #0071E3 | #0071E3 | 实心主按钮、当前页 |
| color-on-primary | #FFFFFF | #FFFFFF | 实心按钮前景 |
| color-link | #0067CB | #82BAFF | 链接、图标操作、选中项文字 |
| color-bg | #FBFBFDED | #11141C | 主内容画布，浅色叠于侧栏同源背景 |
| color-surface | #FFFFFF | #202531 | 表格、内容卡、分段选中面 |
| color-th-bg | #F6F6F8 | #2B3140 | 表头 |
| color-surface-sunken | #EAEAF0 | #2B3140 | 分段控件底面 |
| color-input-bg | #EDEDEF | #2B3140 | 工具栏输入与筛选 |
| color-row-selected | #F2F7FF | #223C5D | 行选中，保留勾选标志 |
| color-popover | #F6F7FA | #222630 | 对话框底面 |
| color-field | #FFFFFF | #2D323E | 对话框输入、身份卡 |
| color-soft | #E9EBF0 | #3C4250 | 次按钮、关闭按钮 |
| text-primary | #1D1D1F | #F4F5FA | 标题、主要信息 |
| text-secondary | #414958 | #D0D7E4 | 普通操作、辅助正文 |
| text-caption | #626977 | #B0BBCE | 编号、时间、说明 |
| border-divider | #0000000C | #FFFFFF14 | 行分隔与表格外沿 |
| border-input | slate-500 | slate-400 | 输入与选择控件边界，与内外背景对比度均至少 3∶1。成功态描边使用 color-success-fg |
| border-focus | #0067CB | #82BAFF | 键盘焦点 |
| mask-soft | #12203B35 | #00000066 | 模态背景 |

标题、品牌与主要表面取自原型。辅助文字、深色遮罩和部分交互色为可读性推断。主按钮悬停及按下时向黑色分别混合 6%、12%。浅底悬停使用链接色低透明度叠层，选中状态保留勾选或文字标识。禁用操作透明度 0.5，禁止响应点击。

### 2.2 功能色与渐变

成功、警告、危险、信息沿用 `color-{success,warning,danger,info}` 系列。状态点取基础色，文字取 `-fg`，提示底取 `-bg`。停用状态使用 `color-neutral-fg` 和文字。危险确认按钮使用 `color-danger`，设计目标为 #DB3837 配白字。浅色底上的危险文字单独使用 `color-danger-fg`。普通正文对比度至少 4.5∶1，必要控件边界和焦点至少 3∶1，透明背景按合成结果检查。

- 浅色管理端场景在整个视口绘制 #F5F5F7 底色与左上 #CFDEF8、左下 #E1DAFF 光晕，再由侧栏覆盖 #FFFFFF6B 并模糊 40px；不得把光晕压缩到侧栏宽度。深色场景使用 140° 的 #1C2B44 至 #161725 渐变，侧栏覆盖 #FFFFFF04。内容区单独铺底，不覆盖侧栏下方的渐变。
- 头像色组按「亮部 / 中部 / 底部 / 字色」建立独立变量，两种主题沿用同一组。头像颜色不表达权限或在线状态。

| 色组 | 亮部 | 中部 | 底部 | 字色 |
|---|---|---|---|---|
| 薄荷 | #D9F3EB | #90DFCA | #54BFA6 | #206B59 |
| 天蓝 | #E2EEFF | #A2CAFF | #669FEF | #305D98 |
| 藤紫 | #EEE7FC | #CEB5FC | #A489EB | #69499A |
| 玫瑰 | #FBE4EC | #FFBAD1 | #EF88AB | #994362 |
| 杏橙 | #FFECD9 | #FFCC99 | #F3A360 | #94531F |

## 3. 字体系统

`font-sans` 按 -apple-system、BlinkMacSystemFont、PingFang SC、Microsoft YaHei、system-ui、sans-serif 回退。编号与分页启用等宽数字，中文正文保持自然字距。

| 层级 | 字号 / 行高 | 字重 | 用法 |
|---|---|---|---|
| 页面标题 | 33 / 42 | 700 | 字距 −1px，窄屏降至 24 / 32 |
| 弹窗标题 | 20 / 28 | 600 | 单行优先，避免重复副标题 |
| 分区、身份名称 | 16 / 24 | 600 | 与次要信息拉开层次 |
| 正文、表单、按钮 | 14 / 22 | 400、500 | 姓名等强调项取 600 |
| 表头、分段操作 | 13 / 20 | 400、500 | 表头使用次级文字 |
| 编号、计数、时间 | 12 / 18 | 400、500 | 不承载唯一关键提示 |

行高和窄屏标题为推断。长名称允许换行或省略，省略内容可通过键盘聚焦或触控查看。错误说明完整换行。

## 4. 间距系统

基础间距 `space-1` 为 4。常用阶梯为 4、8、12、16、20、24、32、40、48、64。基准页中的光学对齐尺寸作为组件规格保存。

| 场景 | 间距 |
|---|---|
| 图标与文字、主次信息 | 4–8 |
| 相邻工具按钮、批量按钮 | 8 |
| 表单字段、内容卡片 | 16 |
| 弹窗边缘、标题到主体、主体到底部 | 24、20、24 |
| 管理端主内容左右、侧栏左右 | 46（大于 1320px）或 26、16 |
| 移动端页面左右、卡片之间 | 16、12 |

## 5. 圆角系统

基础阶梯保留 `radius-none/sm/md/lg/xl/pill`，依次为 0、6、8、12、16、999。组件级圆角分别为输入框 10、分段底与弹窗按钮 11、身份卡 16、表格 18、弹窗 23。圆形头像、页码和胶囊主按钮使用 pill。选中与悬停沿用原轮廓。

输入框可用 `--bx-shadow-input-autofill` 覆盖浏览器自动填充底色，使其与当前主题的 `--bx-color-field` 一致，保留外层聚焦和校验边框。

目录组件光学对齐：复选框圆角 `radius-checkbox` 4px，状态点 `radius-round` 50%；分段控件内缩 `space-segment-inset` 3px，批量按钮文字间距 `space-action-caption` 5px。`border-checkbox`、`color-bulk-count-bg` 和 `color-status-off` 分别复用辅助文字、分隔线和禁用文字的主题色值，不改浅色或深色的实际显示。

## 6. 阴影系统

| 层级 | 浅色目标 | 深色策略 |
|---|---|---|
| 内容面 shadow-sm | 0 3px 16px #00000005 | 以表面明度和分隔线区分 |
| 菜单 shadow-md | 0 8px 28px #0917301A | 同几何，色值 #00000040 |
| 弹窗 shadow-lg | 0 24px 80px #0917303B，叠加 0 4px 12px #0917300D | 同几何，分别取 #00000066、#00000026 |
| 焦点 shadow-focus | 2px 实线焦点环，外偏移 2px | 同尺寸，使用深色焦点色 |

菜单和深色阴影为推断。正文单元格与每个行内按钮不单独投影。头像高光和内阴影仅用于头像。

## 7. 层级与遮罩

沿用 `z-base/sticky/dropdown/overlay/modal/toast/tooltip`，分别为 0、10、30、40、50、60、70。弹窗内菜单挂到当前弹窗浮层上下文，避免落到遮罩后方。焦点限制在最上层弹窗内。侧栏背景模糊 40，模态背景模糊 4。无模糊支持时使用不透明表面，仍须区分前后层。

## 8. 组件规范

本节沿用既有组件分类。Vue 3 与 Element Plus 承担组件行为，Tailwind 引用项目变量，图标统一使用 `@iconify/vue`。品牌使用[当前已确认标志](../../../repair-web/src/assets/brand-logo.svg)（透明蓝色校楼线稿；原 baseline/logo.png 仅保留旧版归档，运行界面不再引用）。所有图标按钮提供可访问名称，装饰图标对辅助技术隐藏。下文尺寸为桌面规格，触屏热区见 §9.1。

### 8.1 Button

- 页面主操作高 37，水平内边距 19，主色胶囊配反白文字。次操作同高，使用浅底与正文色。每个操作区只突出一个主动作。
- 顶栏图标按钮统一 38×38，图标 22，四边留白 8，间隔 8。悬停出现轻底，焦点环不改变占位。
- 加载时保留宽度并防止重复提交。取消保持中性，危险确认使用危险实色。危险操作与普通操作同时出现时用动词明确区分。

### 8.2 Input / Select / Textarea

筛选控件高 37，表单控件高 42，多行输入最小高 88。筛选使用工具栏底色，弹窗使用字段底色。标签常显，示例不代替标签。聚焦时使用焦点色，校验失败在字段下方说明具体问题并关联错误文本。

页面和弹窗共用 DirectorySelect 的菜单样式；表单弹层挂在当前弹窗，Esc 先收菜单。业务表单菜单宽度至少等于触发器。用户目录的组织、状态和分页按原型：桌面组织触发器宽 162、高 37；浮层宽 246、圆角 16、内距 7、选项高 35。搜索置于弹层内，高 34；窄屏浮层限宽、热区提升至 44。目录浮层配色用 picker 专用 Token：浅色近白底、淡蓝选中和深蓝文字，深色蓝灰底、蓝色选中和浅蓝文字。触发器打开时只有一圈蓝色外沿。当前项带勾选，键盘活动项有浅底，禁用项不可选。展开时箭头旋转，空间不足向上翻转，长列表内部滚动。方向键移动，Enter 选择，Esc 逐层关闭并返回触发器。收起后显示选中文本。

### 8.3 Card

普通卡片内边距 16 或 24，使用内容面、细边与轻阴影。身份卡左侧为头像、姓名和编号，右侧为所属单位和角色。长文本先换行，窄屏改为上下排列。仅可点击卡片提供悬停和焦点样式。

### 8.4 Table

| 部位 | 规格与行为 |
|---|---|
| 表头与行 | 表头高 44，标准双行内容行高至少 70。使用横向细分隔，避免竖向重网格。行悬停弱于选中，勾选后整行着色 |
| 行操作 | 右对齐，中性底分段组，内边距 2，各段约 30 高，图标 16 配 13 号文字。段间细线，常用动作直接可见。危险文字用危险前景，恢复用成功前景 |
| 选择 | 桌面复选框 16，表头区分未选、部分、全选。选中后原位替换筛选工具栏，保留表格起始位置，明确选择范围与数量 |
| 批量操作 | 按钮统一高 35，宽度 `clamp(112px, 9.5vw, 128px)`。计数徽标至少 18×18，计数为零时操作禁用。取消选择同尺寸，使用中性底、关闭图标和文字 |
| 分页 | 页码、方向键、省略号占位统一 32×32，间隔 4。当前页使用主色圆底，字号与未选中一致。首尾禁用越界方向，切换不引起位移 |

列设置按基准使用左侧语义图标和名称、右侧 36×22 开关，四行等高 50；标题、选项卡片和底部操作共用 24px 内边距。全部显示只修改当前草稿，应用后更新表格，取消丢弃草稿。窄屏先让工具栏换行，表格独立横向滚动，焦点项自动滚入可见区域。

### 8.5 Tag / Status Badge

状态点 8，旁边保留文字，间隔 8。运行正常使用成功色，停用使用中性色。计数使用浅底胶囊与等宽数字，数量变化不挤压相邻操作。静态状态不显示按钮悬停效果。

### 8.6 Tabs

浅槽分段控件内缩 3，选中面高 31，使用内容面、轻阴影和加粗文字。切换时各段保持原宽，方向键可移动。窄屏允许分段区横向滚动并露出当前项。

### 8.7 Sidebar Nav

品牌标志约 42×42，下面保留分组标题的空间。一级行高 42，图标靠左对齐，子级缩进 24。可展开节点带方向标识并同步 `aria-expanded`。当前项使用主色浅底和强调文字，父级保留路径提示。折叠时保留顶部分隔与一级图标纵向位置，隐藏项退出焦点顺序。图标支持聚焦显示名称和打开子菜单，恢复展开后保留路径。侧栏底部的身份区打开个人资料；退出登录先确认，默认焦点为取消。

### 8.8 Dialog

管理端业务弹窗共用 AdminDialogHeading 的图标、标题和说明。

文件导入外壳使用 AdminImportDialog，共用既有 480px 宽、标题、主体、取消和确认页脚；业务提交、模板下载及结果状态由调用方提供。当前用户导入与知识库均复用该组件。

默认宽 454，文件导入宽 480，最大宽度为视口减 32，最大高度 85vh。采用弹窗底面、细边及大阴影。标题区左侧可放 44×44 语义图标，右侧圆形关闭按钮。主体超高独立滚动，底部按钮高 37、最小宽 80，右对齐。

确认单个对象时展示一张身份卡，多个对象使用可滚动名单。重置密码与禁用确认保留标题、身份卡和明确的确认动词，去掉重复的彩色后果说明块。重置使用主色，禁用使用危险色。提交错误就地显示。危险确认初始焦点落在取消，关闭后返回原触发器。

### 8.9 Toast

短反馈使用浮层表面、状态图标与一句结果，内边距 12–16，距离窗口边缘至少 16。成功反馈约 3 秒后消失，聚焦时暂停。业务操作失败、运行异常等非字段级异常复用现有错误链路的 DiagnosticErrorNotice 右上侧浮层，不使用普通 Toast 或内容区通栏彩色长框；有真实错误编号时展示及复制，无编号的已知业务异常显示具体原因、处理建议及可用业务标识，不伪造错误编号。持续异常可关闭，按业务对象和异常状态变化触发，禁止轮询重复弹出。无数据的页面读取失败仍用居中错误空态；字段校验、必须就地修正的错误仍保留在操作位置。状态更新通过无障碍实时区域播报。

### 8.10 Theme Toggle

与通知、帮助并列于顶栏右侧，尺寸遵循 §8.1。浅色显示太阳，深色显示月亮，一次只显示一个图标。可访问名称说明切换目标。点击或键盘触发同一段动效，切换后记住偏好。

### 8.11 Timeline

沿用项目时间线语义。节点 8，连接线 1，条目间隔 16。时间使用辅助文字，当前节点使用主色，异常节点同时显示原因。历史条目按时间顺序阅读，可展开项提供键盘入口。

### 8.12 Upload

初始拖放区最小高 186，圆角 17，虚线边框，图标、动作和格式限制居中。拖入时加强焦点色，支持点击和键盘选文件。选好文件后切换为紧凑文件卡，展示文件名、大小和更换入口，模板下载放在底栏左侧。

AdminFileUpload 为通用文件选取区，复用既有 csv-upload 的布局、虚线拖放状态及已选文件卡；文件格式、限制与校验文案由业务调用方提供。用户 CSV 与知识库 CSV/Markdown 共用同一实现，用户批量 Job 与知识库同步导入逻辑仍独立。

校验失败说明具体行号、缺失字段或修正动作，不重复整串表头。校验中和失败时禁用确认，通过后展示可提交数量。业务限制、失败行处理和重试范围由对应功能设计定义。

### 8.13 AI Chat Bubble

沿用对话组件约定。气泡最大宽度为容器的 80%，内边距 12–16。用户消息使用主色浅底，回复使用内容面。长文本换行，代码块内部滚动。生成中显示可停止状态，失败时在当前消息旁提供重试。

### 8.14 Avatar

表格头像直径 38，身份卡 44，圆形，姓氏居中，字重 600。按稳定身份标识分配 §2.2 色组，跨排序、翻页及弹窗保持一致。底层使用 155° 三段渐变，中色位于 68%。高光中心在 32% / 15%，向外淡出至 44%，底边加入同色内阴影，外侧保留一层低透明度贴地阴影；姓名首字符为 15px，使用微弱高光。避免深灰实心头像与高饱和外发光。

### 8.15 Empty / Loading / Error

空状态在内容面内居中竖排，图标、标题、可执行动作间隔 8–12。无匹配时提供清空筛选，无数据时按权限提供创建入口。加载保留表头和行骨架。请求失败保留筛选与已有输入，显示重试入口。内容区无数据且后端未启动、服务不可达或加载失败时，统一复用 AdminEmptyState：居中圆形图标、简洁标题及可执行的重试按钮；禁止用横跨内容区的长条警告框或由多个空态和全局诊断框重复提示。已有数据或正在编辑时保留数据和输入，局部清晰提示错误；有真实追踪号时仍提供诊断。无权限、无结果与加载失败分别说明。

## 9. 布局规范

### 9.1 全局布局基础

管理端列表和独立导入页复用 AdminPage。内容铺满侧栏右侧可用宽度，根滚动区稳定预留滚动条。 打开或关闭模态弹窗时应锁定背景滚动，但不得再次扣除滚动条宽度；背景内容宽度及右侧对齐线保持不变。顶部和左右间距一致，<768px 为 16px，768–1320px 为 26px，更宽时为 46px。标题和操作区顶部对齐，操作按钮高 40px、胶囊圆角。标题区下留 24px，业务筛选、表格和分页由内容插槽提供。

管理端以 1275×732 的已确认桌面视图为参照，兼顾 1366px 桌面。用户端与维修端沿用 390px 移动优先设计，最小支持 320px。以下响应式规则沿用项目约束，窄屏适配需单独验证。

| 视口 | 管理端页面壳 | 用户端与维修端 |
|---|---|---|
| <768 | 保留 48px 图标栏，完整导航转抽屉，内容左右 16，工具栏换行 | 48 顶栏、单列、左右 16，按任务使用底部导航或操作栏 |
| 768–1023 | 默认 78 折叠侧栏，指标两列，表格局部滚动 | 桌面顶栏，空间允许时双栏 |
| 1024–1320 | 216 侧栏、65 顶栏、内容左右 26，侧栏可收至 78 | 内容最大 1080，主次栏间隔 20 |
| ≥1321 | 236 侧栏、65 顶栏、内容左右 46，目录占满可用宽度 | 保持阅读宽度 |

- 管理端侧栏固定于视口，目录区独立滚动，账户区位于底部。顶栏左侧为折叠按钮和面包屑，右侧为全局工具。内容标题、筛选和主体共享左右对齐线。
- 桌面使用 12 列栅格，管理端间隔 16。列表模式按标题、工具栏、数据面、分页排列。详情模式主次栏按 8∶4，窄屏主栏优先。表单模式单列分组。概览模式指标按 4、2、1 列递减。页面采用何种模式写在功能设计 §3.1。
- 触屏热区至少 44×44，不互相覆盖。底部导航高 56，固定操作栏高 88，两者同时存在时内容预留 160 加安全区。仅显示一种时按其实际高度加 16 与 `env(safe-area-inset-bottom)`。页面本身不得横向溢出。

## 10. 动效规范

| 交互 | 时长 | 过程 |
|---|---|---|
| 悬停与按下 | 120–150 | ease-out，改变底色或明度 |
| 下拉菜单 | 160 | 从触发器一侧淡入，箭头旋转 180° |
| 弹窗 | 200 | ease-out，小幅上移并淡入，遮罩同步出现 |
| 侧栏与折叠详情 | 200 | AppCollapse 高度及透明度平滑变化；侧栏箭头旋转同步；折叠后子项不可聚焦，选中块随重排移动或隐藏；回访表单保持原布局 |
| 分段选项与侧栏导航选中切换 | 200 | 单一选中底块滑向目标；复用实际选项坐标，不重复铺底或改变尺寸；首次定位、重排和减少动效时直接显示目标 |
| 主题切换 | 310 + 310 | 旧图标 0° 至 87° 加速淡出，中点切换主题，新图标从 −87° 至 0° 减速淡入 |
| 主题表面 | 320 / 250 | 背景与文字分别过渡，避免整页闪白 |
| 内容加载骨架屏 | 1400 循环 | Element Plus Skeleton 统一扫光，浅/深主题现有表面 Token；表格按行列、列表按条目、详情按字段、看板按卡片，减少动效时静止；成功/真实空态/失败后立即移除 |

关键帧仅改变必要属性，日月围绕图标下方的轴心转动。过渡期间防止重复触发，结束或被中断后恢复按钮。`prefers-reduced-motion: reduce` 下移除位移、旋转和骨架扫光，直接显示目标状态。焦点、错误和选中反馈即时可见。

## 附录 A · Light / Dark 快速对照

| 核对项 | 浅色 | 深色 |
|---|---|---|
| 侧栏 | 淡蓝至淡紫光晕 | 蓝黑渐变 |
| 主体 | 浅灰画布、白色内容面 | 深色画布、较亮内容面 |
| 弹层 | 柔灰底、白色字段 | 石墨底、提亮字段 |
| 操作 | 实心主色、深蓝链接 | 实心主色、浅蓝链接 |
| 头像 | 保留高光与底边层次 | 同一色组，阴影不发光 |

对照截图时同时检查未选、部分选择、全选、空结果、菜单展开、弹窗错误与键盘焦点。原型确认只覆盖设计方向，实际验收以各功能的浏览器证据为准。

## 附录 B · 基础 Token 公式

- 间距阶梯为 `4px × n`，组件专属尺寸见 §4–8。热区内边距为（目标尺寸 − 图标尺寸）÷ 2。
- 可用内容宽度为视口宽度减侧栏占位和两侧留白，再应用容器上限。对话框宽度取规格宽与视口减 32 的较小值。
- 透明叠层逐层按 `前景 × α + 背景 × (1 − α)` 合成，再核对文字对比度。颜色只在 Token 层定义。
- 新组件先进入候选规范，完成实现与视觉验证后纳入 §8。组件登记、页面设计和验收归属见 [UI 目录说明](README.md)。

### 用户档案目录控件

院系和部门沿用 §8.2 的表单选择器。楼栋目录与其共用弹层和输入边界 Token，校区及分区用可展开的分组，只有具体楼栋可选。值以完整路径区分同名叶节点；支持搜索、清空、键盘退出，并明确区分无结果、未加载目录和历史值未匹配。

## 附录 C · 正式 Token 检索元数据

本附录为全局设计规范内正式 Token 分类索引，从已有真实 Token 定义初始化正式资源，保留第一阶段的分类及未分类标记。用途已有规范时仅保留精确规范引用，语义未记录不补造。变量值及主题定义始终取自真实 CSS 源，不在本表复制。实际使用位置是初始化时可追溯的静态 var() 与 CSS 属性访问引用所在文件（也包含 Token 之间的定义依赖），不是预计使用次数；— 表示暂无静态证据或该字段未记录。

组件与 Token 晋升时才同步增量维护正式设计规范：组件更新 §8 相应职责、使用边界或公共交互规范，Token 更新对应语义规范和本附录的检索登记。首次新增的真实资源只登记到独立候选表，不提前升级为正式规范；第二处实际使用确认同职责或同语义后才能迁入正式。附录 B 所述候选规范收录仍需满足本规则，不能仅凭初次完成或查询次数晋升。Token 定义和值仍只取真实 CSS 源。

| ID | 分类 | 子分类 | 语义 | 规范引用 | 定义文件 | 实际使用位置 |
|---|---|---|---|---|---|---|
| `--bx-amber-100` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-amber-400` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-amber-500` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-amber-600` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-amber-700` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-blue-100` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-blue-300` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-blue-400` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-blue-50` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-blue-500` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-blue-600` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-blue-700` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-blue-800` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-blue-900` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-blur-lg` | 未分类 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-blur-md` | 未分类 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-blur-none` | 未分类 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-blur-sidebar` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-blur-sm` | 未分类 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-border-checkbox` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-border-danger` | 颜色 | 边框 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-border-default` | 颜色 | 边框 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/ReportView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-border-divider` | 颜色 | 边框 | — | `.BearWhite/sdlc-workflow/ui/design.md#L46` | `repair-web/src/styles/tokens.css` | `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/components/TicketTimeline.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tailwind.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/CategoryView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/tailwind.config.ts` |
| `--bx-border-focus` | 颜色 | 边框 | — | `.BearWhite/sdlc-workflow/ui/design.md#L48` | `repair-web/src/styles/tokens.css` | `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/styles/tailwind.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-border-input` | 颜色 | 边框 | — | `.BearWhite/sdlc-workflow/ui/design.md#L47` | `repair-web/src/styles/tokens.css` | `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/components/AdminImportDialog.vue` |
| `--bx-border-input-hover` | 颜色 | 边框 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/components/AdminFileUpload.vue`; `repair-web/src/components/AdminImportDialog.vue` |
| `--bx-border-picker` | 颜色 | 边框 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-border-strong` | 颜色 | 边框 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/TicketRepairProgress.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/user/ReportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-card-gap` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-card-padding` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/tailwind.config.ts` |
| `--bx-color-avatar` | 颜色 | 未分类 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-color-bg` | 颜色 | 背景 | — | `.BearWhite/sdlc-workflow/ui/design.md#L34` | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tailwind.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/user/ReportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-bulk-count-bg` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue` |
| `--bx-color-campus` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/user/UserHomeView.vue` |
| `--bx-color-columns-switch-off` | 颜色 | 未分类 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-color-columns-switch-on` | 颜色 | 未分类 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-color-columns-symbol` | 颜色 | 未分类 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue` |
| `--bx-color-danger` | 颜色 | 状态 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tokens.css`; `repair-web/tailwind.config.ts` |
| `--bx-color-danger-active` | 颜色 | 状态 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css` |
| `--bx-color-danger-bg` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-danger-fg` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-color-danger-hover` | 颜色 | 状态 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css` |
| `--bx-color-dialog-danger-symbol` | 颜色 | 状态 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue` |
| `--bx-color-directory-count` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminPage.vue` |
| `--bx-color-directory-row-tools` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/directory.css` |
| `--bx-color-directory-secondary` | 颜色 | 品牌 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminPage.vue` |
| `--bx-color-field` | 颜色 | 背景 | — | `.BearWhite/sdlc-workflow/ui/design.md#L41` | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/auth/LoginView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-color-info` | 颜色 | 状态 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/tailwind.config.ts` |
| `--bx-color-info-bg` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-color-info-fg` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-color-input-bg` | 颜色 | 背景 | — | `.BearWhite/sdlc-workflow/ui/design.md#L38` | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/tailwind.config.ts` |
| `--bx-color-link` | 颜色 | 品牌 | — | `.BearWhite/sdlc-workflow/ui/design.md#L33` | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-color-nav-active-bg` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-color-nav-active-text` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-color-nav-child-bg` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-color-nav-child-text` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-color-nav-icon` | 颜色 | 图标 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-color-neutral-bg` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/NoticeList.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-neutral-fg` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-on-primary` | 颜色 | 品牌 | — | `.BearWhite/sdlc-workflow/ui/design.md#L32` | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-picker-hover` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-color-picker-panel` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-color-picker-search` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue` |
| `--bx-color-picker-selected-bg` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-color-picker-selected-text` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-color-picker-text` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue` |
| `--bx-color-picker-trigger` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-color-popover` | 颜色 | 背景 | — | `.BearWhite/sdlc-workflow/ui/design.md#L40` | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/tailwind.config.ts` |
| `--bx-color-primary` | 颜色 | 品牌 | — | `.BearWhite/sdlc-workflow/ui/design.md#L31` | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/TicketTimeline.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/user/ReportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-primary-active` | 颜色 | 品牌 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/tailwind.config.ts` |
| `--bx-color-primary-hover` | 颜色 | 品牌 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/tailwind.config.ts` |
| `--bx-color-primary-subtle` | 颜色 | 品牌 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/user/ReportView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-color-ring` | 颜色 | 品牌 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-color-row-hover` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/NoticeList.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/ReportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-row-selected` | 颜色 | 背景 | — | `.BearWhite/sdlc-workflow/ui/design.md#L39` | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-secondary` | 颜色 | 品牌 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-color-soft` | 颜色 | 背景 | — | `.BearWhite/sdlc-workflow/ui/design.md#L42` | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/user/ReportView.vue`; `repair-web/src/views/worker/WorkerTasksView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminImportDialog.vue` |
| `--bx-color-status-off` | 颜色 | 未分类 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/TicketTimeline.vue`; `repair-web/src/views/admin/directory.css` |
| `--bx-color-success` | 颜色 | 状态 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/TicketRepairProgress.vue`; `repair-web/src/components/TicketTimeline.vue`; `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/tailwind.config.ts` |
| `--bx-color-success-bg` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/worker/WorkerTasksView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-success-fg` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/worker/WorkerTasksView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-surface` | 颜色 | 背景 | — | `.BearWhite/sdlc-workflow/ui/design.md#L35` | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/admin-segments.css`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/ReportView.vue`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-surface-header` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-color-surface-sidebar` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css`; `repair-web/src/styles/tokens.css`; `repair-web/tailwind.config.ts` |
| `--bx-color-surface-sunken` | 颜色 | 背景 | — | `.BearWhite/sdlc-workflow/ui/design.md#L37` | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/admin-segments.css`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-color-th-bg` | 颜色 | 背景 | — | `.BearWhite/sdlc-workflow/ui/design.md#L36` | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/tailwind.config.ts` |
| `--bx-color-upload-idle` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-color-warning` | 颜色 | 状态 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/tailwind.config.ts` |
| `--bx-color-warning-bg` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-color-warning-fg` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-columns-heading-height` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue` |
| `--bx-columns-knob-size` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-columns-knob-travel` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-columns-row-height` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-columns-toggle-duration` | 动效 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-columns-track-height` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-columns-track-width` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-content-max` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-dialog-width` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css` |
| `--bx-duration-base` | 动效 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-duration-fast` | 动效 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-duration-medium` | 动效 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/user/ReportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-duration-orbit` | 动效 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/ThemeToggle.vue` |
| `--bx-duration-slow` | 动效 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-duration-toast` | 动效 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-ease-out` | 动效 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/AdminEmergencyDutyView.vue` |
| `--bx-ease-standard` | 动效 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/user/ReportView.vue` |
| `--bx-font-bold` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/views/admin/admin-segments.css` |
| `--bx-font-medium` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue` |
| `--bx-font-mono` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-font-number` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-font-regular` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/directory.css` |
| `--bx-font-sans` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tailwind.css`; `repair-web/src/styles/tokens.css` |
| `--bx-font-semibold` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminPage.vue`; `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tailwind.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/auth/LoginView.vue`; `repair-web/src/views/user/ReportView.vue`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/src/components/AdminImportDialog.vue` |
| `--bx-form-gap` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css` |
| `--bx-gradient-admin-scene` | 颜色 | 状态 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-gradient-avatar` | 未分类 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-gradient-panel` | 颜色 | 状态 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-green-100` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-green-400` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-green-500` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-green-600` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-green-700` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-header-height` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-icon-lg` | 未分类 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-icon-md` | 未分类 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-icon-sm` | 未分类 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-icon-xl` | 未分类 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-inline-gap` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-kpi-gap` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-leading-normal` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminPage.vue`; `repair-web/src/styles/tokens.css` |
| `--bx-leading-relaxed` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/user/ReportView.vue` |
| `--bx-leading-tight` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/user/ReportView.vue` |
| `--bx-mask-soft` | 颜色 | 遮罩 | — | `.BearWhite/sdlc-workflow/ui/design.md#L49` | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/CategoryView.vue` |
| `--bx-mask-strong` | 颜色 | 遮罩 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/ProductionEmergencyView.vue` |
| `--bx-nav-child-height` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-nav-item-height` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-navy-700` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-navy-800` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-navy-900` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-navy-950` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-page-padding` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-picker-blur` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-picker-duration` | 动效 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-picker-height` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue` |
| `--bx-picker-option-height` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-picker-organization-width` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-picker-search-height` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-picker-width` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-radius-checkbox` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-radius-columns-pane` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-radius-columns-symbol` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue` |
| `--bx-radius-control` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/user/ReportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-radius-dialog` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/tailwind.config.ts` |
| `--bx-radius-group` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/admin-segments.css`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/ReportView.vue`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-radius-lg` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-radius-md` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/admin-segments.css`; `repair-web/tailwind.config.ts` |
| `--bx-radius-nav` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css`; `repair-web/src/views/admin/directory.css` |
| `--bx-radius-none` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-radius-picker-option` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/user/UserOrdersView.vue` |
| `--bx-radius-pill` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/AdminPage.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tailwind.css`; `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/worker/WorkerTasksView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminImportDialog.vue` |
| `--bx-radius-round` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/TicketTimeline.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/directory.css` |
| `--bx-radius-sm` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/tailwind.config.ts` |
| `--bx-radius-table` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/tailwind.config.ts` |
| `--bx-radius-upload` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/user/ReportView.vue`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-radius-xl` | 圆角 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-red-100` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-red-400` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-red-500` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-red-600` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-red-700` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-shadow-avatar` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-shadow-avatar-text` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-shadow-columns-knob` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-shadow-focus` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/user/ReportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-shadow-input` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/CategoryView.vue`; `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-shadow-input-autofill` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/auth/LoginView.vue` |
| `--bx-shadow-input-danger` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/user/ReportView.vue` |
| `--bx-shadow-input-disabled` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css` |
| `--bx-shadow-input-error` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-shadow-input-focus` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/CategoryView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/auth/LoginView.vue` |
| `--bx-shadow-input-hover` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/auth/LoginView.vue` |
| `--bx-shadow-input-success` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css` |
| `--bx-shadow-lg` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/tailwind.config.ts` |
| `--bx-shadow-md` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-shadow-picker` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-shadow-picker-option` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-shadow-picker-search` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-shadow-picker-trigger` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue` |
| `--bx-shadow-sm` | 阴影 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/admin-segments.css`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/ReportView.vue`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-sidebar-gradient` | 颜色 | 背景 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-sidebar-mini` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-sidebar-wide` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-sidebar-width` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-size-control` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/CategoryView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-size-field` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-size-option` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css` |
| `--bx-size-pager` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-size-tool` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-size-touch` | 尺寸 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tailwind.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/AdminTicketsLayoutPreview.vue`; `repair-web/src/views/admin/AdminTicketsView.vue`; `repair-web/src/views/admin/CategoryView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/auth/LoginView.vue`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-sky-100` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-sky-200` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-sky-300` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-sky-400` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-sky-50` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-sky-700` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-sky-800` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-sky-900` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-slate-100` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-slate-150` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-slate-200` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-slate-300` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-slate-400` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-slate-50` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-slate-500` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-slate-600` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-slate-700` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-slate-800` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-slate-900` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-space-1` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/components/TicketTimeline.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/AdminTicketsLayoutPreview.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/ReportView.vue`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/src/views/worker/WorkerTasksView.vue` |
| `--bx-space-10` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/components/AdminPage.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportView.vue` |
| `--bx-space-12` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/user/ReportView.vue` |
| `--bx-space-16` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/auth/AuthShell.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/user/ReportView.vue` |
| `--bx-space-2` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/AdminPage.vue`; `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/components/TicketTimeline.vue`; `repair-web/src/styles/tailwind.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/AdminTicketsLayoutPreview.vue`; `repair-web/src/views/admin/AdminTicketsView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/ReportView.vue`; `repair-web/src/views/worker/WorkerTasksView.vue`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-space-3` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/TicketTimeline.vue`; `repair-web/src/styles/tailwind.css`; `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/auth/LoginView.vue`; `repair-web/src/views/user/ReportView.vue`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-space-4` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/AdminPage.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/components/TicketTimeline.vue`; `repair-web/src/components/auth/AuthShell.vue`; `repair-web/src/styles/tailwind.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/AdminTicketsLayoutPreview.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/ReportView.vue`; `repair-web/src/views/user/UserOrdersView.vue` |
| `--bx-space-5` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/TicketTimeline.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tailwind.css`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/user/ReportView.vue`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/src/components/AdminImportDialog.vue`; `repair-web/src/views/admin/AdminKnowledgeView.vue` |
| `--bx-space-6` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tailwind.css`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/admin-segments.css`; `repair-web/src/views/admin/directory.css` |
| `--bx-space-8` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/components/TicketRepairProgress.vue`; `repair-web/src/components/auth/AuthShell.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/AdminTicketsLayoutPreview.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/AdminKnowledgeView.vue` |
| `--bx-space-action-caption` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-space-admin-wide` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tokens.css` |
| `--bx-space-columns-actions` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-space-columns-footer` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue` |
| `--bx-space-columns-header` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/views/admin/directory.css` |
| `--bx-space-columns-label-gap` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-space-columns-track` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/admin/UserAdminView.vue` |
| `--bx-space-compact` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue` |
| `--bx-space-directory-primary` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-space-half` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/TicketRepairProgress.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/UserOrdersView.vue` |
| `--bx-space-nav-group` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-space-nav-inline` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-space-picker-option-padding` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/views/admin/directory.css` |
| `--bx-space-picker-padding` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue` |
| `--bx-space-picker-search-padding` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminPage.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/views/admin/directory.css` |
| `--bx-space-picker-trigger-padding` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/BuildingTreeSelect.vue`; `repair-web/src/components/DirectorySelect.vue` |
| `--bx-space-segment-inset` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminPage.vue`; `repair-web/src/views/admin/admin-segments.css`; `repair-web/src/views/user/UserOrdersView.vue` |
| `--bx-table-cell-x` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-table-cell-y` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-table-row` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/directory.css`; `repair-web/tailwind.config.ts` |
| `--bx-text-12` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tailwind.css`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/src/views/worker/WorkerTasksView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-text-13` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/admin-segments.css`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-text-14` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminPage.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-text-15` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/tailwind.css` |
| `--bx-text-16` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-text-18` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DispatchNotices.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-text-19` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue` |
| `--bx-text-20` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue` |
| `--bx-text-24` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-text-28` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-text-32` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-text-campus` | 颜色 | 原始色阶 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/views/user/UserHomeView.vue` |
| `--bx-text-caption` | 颜色 | 文字 | — | `.BearWhite/sdlc-workflow/ui/design.md#L45` | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/components/AdminPage.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tailwind.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/AdminDispatchView.vue`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/ReportView.vue`; `repair-web/tailwind.config.ts` |
| `--bx-text-disabled` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/components/NotificationCenter.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/AdminDispatchWorkersView.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminFileUpload.vue` |
| `--bx-text-inverse` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-text-link` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-text-on-primary` | 颜色 | 文字 | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-text-page` | 间距 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-text-primary` | 颜色 | 文字 | — | `.BearWhite/sdlc-workflow/ui/design.md#L43` | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDialogHeading.vue`; `repair-web/src/components/DirectorySelect.vue`; `repair-web/src/components/NoticeList.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/styles/tailwind.css`; `repair-web/src/styles/tokens.css`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/auth/LoginView.vue`; `repair-web/src/views/user/ReportView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminImportDialog.vue` |
| `--bx-text-secondary` | 颜色 | 文字 | — | `.BearWhite/sdlc-workflow/ui/design.md#L44` | `repair-web/src/styles/tokens.css` | `repair-web/src/components/AdminDirectoryLayout.vue`; `repair-web/src/styles/element-overrides.css`; `repair-web/src/views/ProductionEmergencyView.vue`; `repair-web/src/views/admin/AdminEmergencyDutyView.vue`; `repair-web/src/views/admin/UserAdminView.vue`; `repair-web/src/views/admin/UserImportTaskResult.vue`; `repair-web/src/views/admin/UserImportView.vue`; `repair-web/src/views/admin/directory.css`; `repair-web/src/views/user/ReportView.vue`; `repair-web/src/views/user/UserOrdersView.vue`; `repair-web/src/views/worker/WorkerTasksView.vue`; `repair-web/tailwind.config.ts`; `repair-web/src/components/AdminFileUpload.vue`; `repair-web/src/components/AdminImportDialog.vue` |
| `--bx-tracking-normal` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-tracking-snug` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-tracking-tight` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-tracking-wide` | 字体 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-z-base` | 层级 | — | — | — | `repair-web/src/styles/tokens.css` | — |
| `--bx-z-dropdown` | 层级 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/src/components/DispatchNotices.vue`; `repair-web/tailwind.config.ts` |
| `--bx-z-modal` | 层级 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-z-overlay` | 层级 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-z-sticky` | 层级 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-z-toast` | 层级 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |
| `--bx-z-tooltip` | 层级 | — | — | — | `repair-web/src/styles/tokens.css` | `repair-web/tailwind.config.ts` |

## 附录 D · 目录布局复用规则

<!-- ui-rule: {"id":"admin-directory-layout","requiredComponent":"AdminDirectoryLayout","forbiddenComponents":["AdminPage"],"protectedStyles":[{"selector":".directory-default-toolbar","properties":["display"]},{"selector":".directory-select--page","properties":["width"]}]} -->
