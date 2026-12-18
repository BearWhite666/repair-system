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
