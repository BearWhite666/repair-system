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