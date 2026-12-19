# AuthShell（候选组件）

- 类型：布局外壳（auth 页面专用）
- 路径：`repair-web/src/components/auth/AuthShell.vue`
- 复用场景：`/login`、`/change-password`；后续找回密码、二次验证等认证页复用同一外壳。
- 状态：实现已抽离，两个认证页共同引用；新版状态证据补验后按 B6 收录规范

## 尺寸规格

| 项 | 值 | 说明 |
|---|---|---|
| 外壳最小高度 | 100vh | 登录/改密整页 |
| 品牌区宽度 | 320px（768–1023）/ `minmax(420px, 45%)`（≥1024） | 平板收窄到 320px，卖点仍可见 |
| 品牌区内边距 | 32px（768–1023）/ 48px（≥1024） | 左内边距 |
| 品牌内容最大宽 | 520px | 防止超宽屏文字过长 |
| 品牌标记 | 42px 品牌图 | `--bx-radius-control`；移动端 32px 标记 + 16px 名称 |
| 移动品牌行高度 | 48px | <768px 隐藏卖点，登录品牌行置于插画页头，改密保留顶部条 |
| 表单卡片 | 400px 宽；登录卡在 768–1023 上限 360px | `--bx-radius-dialog`、1px `--bx-border-divider`；登录使用 `--bx-shadow-md`，改密使用 `--bx-shadow-sm`；768px 下表单区左右 24px |
| 卡片内边距 | 32px | `--bx-space-8`；移动端 24px |
| 表单字段间距 | 16px | `--bx-form-gap` |
| 主按钮 | 40px 高、全宽 | Large |

## 状态颜色

| 区域/状态 | 背景 | 文字 | 边框 |
|---|---|---|---|
| 页面 | `--bx-color-bg` | `--bx-text-primary` | — |
| 品牌区 | 登录为 `--bx-color-primary-subtle` 加随主题切换的本地校园背景，改密为 `--bx-gradient-panel` | `--bx-text-primary` / `--bx-text-secondary` | — |
| 卡片 | `--bx-color-surface` | `--bx-text-primary` | `--bx-border-divider` + `--bx-shadow-sm` |
| 错误条 | `--bx-color-danger-bg` | `--bx-color-danger-fg` | `--bx-border-danger` |
| 禁用按钮 | 主色 40% | `--bx-text-on-primary` | — |
| 深色模式 | 同区域 Token 的 Dark 值 | 同左 | 同左 |

## 交互反馈

| 状态 | 效果 |
|---|---|
| 断点切换 | <768px 单栏；768–1023px 双栏 320px，卖点可见；≥1024px 双栏 45%/55% |
| 提交中 | 主按钮 loading、禁用重复提交；输入框保持可读 |
| 错误 | 卡片内错误条 `role="alert"`，图标 + 文字，不仅靠颜色 |
| 焦点 | 输入框聚焦边框变主色 + 3px 焦点环；Tab 顺序按视觉顺序 |
| 主题切换 | 不主动切换；跟随 `html[data-theme]` Token |

## Props / Slots

| 名称 | 类型 | 说明 |
|---|---|---|
| `variant` | `'login' \| 'change'`，默认 `login` | 决定品牌区样式和卡片宽度；仅登录展示校园插画 |
| `brandSubtitle` | `string`，默认“让校园报修更简单” | 品牌区副标题 |
| `slots.brand` | slot | 品牌区正文（卖点或安全说明），外壳负责品牌标记与名称 |
| `slots.default` | slot | 表单卡片内容 |
| `slots.footer` | slot（可选） | 卡片底部说明，如“账号由管理员分配” |

- 外壳不包含业务逻辑，不直接调用 store 或 API。
- 图标只来自 `@iconify/vue` 的 `ph:*`，不使用 Emoji。
