# 千问（Qianwen）Design System — 完整 Design Token 文档

> **来源分析**: `https://www.qianwen.com` — 千问（阿里官方 AI 助手）Web 端产品\
> **技术栈**: React 18 + Tailwind CSS + CSS Custom Properties\
> **版本**: `@ali/qianwen-web@2.12.3`\
> **分析日期**: 2026-06-15

---

## 目录

1. [Design Token 总览](#1-design-token-总览)
2. [色彩体系](#2-色彩体系)
3. [字体系统](#3-字体系统)
4. [间距系统](#4-间距系统)
5. [圆角系统](#5-圆角系统)
6. [阴影系统](#6-阴影系统)
7. [层级与遮罩](#7-层级与遮罩)
8. [组件规范](#8-组件规范)
9. [布局规范](#9-布局规范)
10. [动效规范](#10-动效规范)

---

## 1. Design Token 总览

千问的设计系统基于 CSS 自定义属性（Custom Properties）构建，命名空间为 `--ty-*`。整个 token 系统分为以下层级：

```
基础 Token (Base Tokens)
├── 色彩 (Color)         — --ty-{color-name}
├── 字体 (Typography)    — --ty-font-*, --ty-font-size-*, --ty-line-height-*
├── 间距 (Spacing)       — --ty-spacing-*, --ty-base-spacing
├── 圆角 (Border Radius) — --ty-radius-*
├── 阴影 (Shadow)        — --ty-shadow*
├── 模糊 (Backdrop)      — --ty-backdrop-blur-*
│
语义 Token (Semantic Tokens)
├── 背景色               — --ty-background-{token}
├── 文字色               — --ty-text-{token}
├── 边框色               — --ty-line-{token}
├── 功能色               — --ty-{red|green|blue|orange|...}
│
主题 Token (Theme Tokens)
├── Light Mode (:root)
└── Dark Mode (data-theme=dark)
```

---

## 2. 色彩体系

### 2.1 品牌主色

| Token | Light | Dark | 用途 |
|-------|-------|------|------|
| `--ty-theme-primary` | `#0044FF` (`#04f`) | `#426EFF` | 品牌主色 |
| `--ty-color-primary` | `#0044FF` (`#04f`) | `#426EFF` | 全局主色标识 |
| `--ty-text-theme` | `#0044FF` (`#01f`) | `#426EFF` | 主题文字色 |
| `--ty-line-theme` | `#4D58FF` | `#426EFF` | 主题边框色 |
| `--ty-line-theme50` | `#0044FF80` | `#426EFF80` | 主题边框色(半透明) |
| `--ty-line-theme20` | `#04F3` | `#426EFF33` | 主题边框色(弱) |
| `--ty-gradient-purple` | `linear-gradient(135deg, #0C01DECC 0%, #43FC 100%)` | — | 紫色渐变 |

### 2.2 背景色

#### Light 模式

| Token | 色值 | 用途 |
|-------|------|------|
| `--ty-background-primary` | `#FFFFFF` | 主背景色（页面主体） |
| `--ty-background-base` | `#FFFFFF` | 基础背景色 |
| `--ty-background-pc-sidebar` | `#F7F7F9` | 侧边栏背景 |
| `--ty-background-pop` | `#FFFFFF` | 弹出层背景（Modal/Dropdown） |
| `--ty-background-capsule` | `#FFFFFF` | 胶囊/卡片背景 |
| `--ty-background-card` | `#0044F3` | 卡片背景（透明蓝） |
| `--ty-background-option` | `#22222208` | 选项背景（极浅灰） |
| `--ty-background-option-on` | `#E5ECFF` | 选项选中背景（浅蓝） |
| `--ty-background-tag` | `#2222220F` | 标签背景 |
| `--ty-background-hover` | — | 悬浮态背景 |
| `--ty-background-button` | `#0044FF` (`#01f`) | 主按钮背景 |
| `--ty-background-button-hover` | `#101DD1` | 按钮悬浮背景 |
| `--ty-background-black-button` | `#222222` | 黑色按钮背景 |
| `--ty-background-gray-button-hover` | `#F8F8F8` | 灰色按钮悬浮态 |
| `--ty-background-light` | `#F7F8FC` | 浅色背景区 |
| `--ty-background-light-gray` | `#F5F6F7` | 浅灰背景 |
| `--ty-background-light-grey` | `#E7E7EA` | 中灰背景 |
| `--ty-background-menu` | `#F6F6F6` | 菜单背景 |
| `--ty-background-select` | `#0080FF29` | 选中态背景 |
| `--ty-background-user-query` | `#EBF5FF` | 用户消息气泡背景 |
| `--ty-background-answer-card` | `#FFFFFF99` | 回答卡片背景 |
| `--ty-background-area` | `#0044FF1A` | 区域背景标记 |
| `--ty-background-weaken` | `#0044FF0D` | 弱化背景 |
| `--ty-background-toast` | `#000000` | Toast 背景（纯黑） |
| `--ty-background-floating` | `#0000004D` | 浮动层背景 |
| `--ty-background-overlay` | `#00000033` | 遮罩层背景 |
| `--ty-background-setting` | `#FFFFFF` | 设置面板背景 |
| `--ty-background-input` | `#FFFFFFCC` | 输入框背景 |

#### Dark 模式

| Token | 色值 | 用途 |
|-------|------|------|
| `--ty-background-primary` | `#222222` | 主背景色 |
| `--ty-background-base` | `#222222` | 基础背景色 |
| `--ty-background-pc-sidebar` | `#111112` | 侧边栏背景 |
| `--ty-background-pop` | `#222222` | 弹出层背景 |
| `--ty-background-capsule` | `#2C2C2C` | 卡片背景 |
| `--ty-background-option` | `#FAFBFF0D` | 选项背景 |
| `--ty-background-option-on` | `#2A3457` | 选项选中态 |
| `--ty-background-tag` | `#FAFBFF1F` | 标签背景 |
| `--ty-background-button` | `#426EFF` | 主按钮背景 |
| `--ty-background-button-hover` | `#1F52FB` | 按钮悬浮背景 |
| `--ty-background-black-button` | `#FAFBFF` | 黑色按钮背景 |
| `--ty-background-gray-button-hover` | `#19191A` | 灰色按钮悬浮 |
| `--ty-background-light` | `#141420` | 浅色区 |
| `--ty-background-light-gray` | `#111112` | 浅灰背景 |
| `--ty-background-light-grey` | `#262626` | 中灰背景 |
| `--ty-background-menu` | `#1E1E1E` | 菜单背景 |
| `--ty-background-user-query` | `#293652` | 用户消息气泡背景 |
| `--ty-background-input` | `#212121` | 输入框背景 |

### 2.3 文字色

| Token | Light | Dark | 用途 |
|-------|-------|------|------|
| `--ty-text-primary` | `#222222` | `#FAFBFF` | 主要文字 |
| `--ty-text-secondary` | `#666666` | `#FAFBFFB3` | 次要文字 |
| `--ty-text-caption` | `#999999` | `#FAFBFF80` | 说明文字 |
| `--ty-text-disabled` | `#CCCCCC` | `#FAFBFF3D` | 禁用文字 |
| `--ty-text-white` | `#FFFFFF` | `#FFFFFF` | 白色文字（恒常） |
| `--ty-text-link` | `#003DB8` | `#4A73D8` | 链接文字 |
| `--ty-text-theme` | `#0044FF` | `#426EFF` | 主题色文字 |
| `--ty-text-theme-disabled` | `#0044FF33` | `#426EFF4D` | 主题色禁用 |
| `--ty-text-line-base` | `#222222` | `#FAFBFF` | 文字行底色 |

### 2.4 边框色（Line）

| Token | Light | Dark | 用途 |
|-------|-------|------|------|
| `--ty-line-border` | `#2222220F` | `#FAFBFF1F` | 通用边框/分割线 |
| `--ty-line-heavier` | `#2222221F` | `#FAFBFF33` | 加重视觉边框 |
| `--ty-line-parting` | `#22222208` | `#FAFBFF0D` | 弱分割线 |
| `--ty-line-capsule` | `#0044FF1A` | `#426EFF1A` | 胶囊边框 |
| `--ty-line-circle` | `#FFFFFF` | `#222222` | 圆形元素边框 |
| `--ty-line-tag` | `#0044FF0D` | `#426EFF14` | 标签边框 |

### 2.5 功能色

| Token | Light | Dark | 用途 |
|-------|-------|------|------|
| `--ty-red` | `#FF4040` | `#FF4040` | 危险/错误 |
| `--ty-danger-clicked` | `#DB2323` | `#DB2323` | 危险点击态 |
| `--ty-danger-disabled` | `#FF404080` | `#FF404080` | 危险禁用态 |
| `--ty-danger-background` | `#FF40401A` | `#FF40401A` | 危险背景 |
| `--ty-orange` | `#FF6B3F` | `#FF6B3F` | 警告/橙色 |
| `--ty-yellow` | `#FFD575` | `#FFD575` | 黄色高亮 |
| `--ty-yellow-light` | `#FFFBE5` | `#FFFBE51A` | 浅黄色背景 |
| `--ty-green` | `#1F993F` | `#1F993F` | 成功/绿色 |
| `--ty-cyan` | `#29BECC` | `#91EAF2` | 青色/信息 |
| `--ty-earth` | `#B37536` | `#E7A462` | 大地色/褐色 |

### 2.6 遮罩层

| Token | 色值 | 用途 |
|-------|------|------|
| `--ty-background-mask70` | `#000000B3` (70%) | 强遮罩 |
| `--ty-background-mask50` | `#00000080` (50%) | 中遮罩 |
| `--ty-background-mask10` | `#0000001A` (10%) | 弱遮罩 |
| `--ty-background-mask5` | `#0000000D` (5%) | 最弱遮罩 |

### 2.7 Gradient 渐变

| Token | 值 |
|-------|----|
| `--ty-gradient-purple` | `linear-gradient(135deg, #0C01DECC 0%, #43FC 100%)` |
| `--ty-gradient-dpurple` | `linear-gradient(135deg, #32F 0%, #65F 100%)` |

---

## 3. 字体系统

### 3.1 字体族（Font Family）

#### 多平台适配字体系列

```css
/* 基础字体栈 */
--ty-font-text: /* 根据平台自动切换 */;

/* macOS - 拉丁文字 */
--ty-font-text-mac-latin: -apple-system, BlinkMacSystemFont, "SF Pro Text", system-ui,
  "Helvetica Neue", Helvetica, Arial, sans-serif;

/* macOS - 中文 */
--ty-font-text-mac-zh: "PingFang SC", -apple-system, BlinkMacSystemFont, "Hiragino Sans GB",
  "Hiragino Sans", "SF Pro Text", system-ui, "Noto Sans SC", "Helvetica Neue", Helvetica, Arial, sans-serif;

/* macOS - 日文 */
--ty-font-text-mac-ja: "Hiragino Sans", "Hiragino Kaku Gothic ProN", -apple-system,
  BlinkMacSystemFont, "PingFang SC", "SF Pro Text", system-ui, "Noto Sans JP",
  "Helvetica Neue", Helvetica, Arial, sans-serif;

/* Windows - 拉丁文字 */
--ty-font-text-windows-latin: "Segoe UI", system-ui, Roboto, "Noto Sans", "Helvetica Neue",
  Arial, sans-serif;

/* Windows - 中文 */
--ty-font-text-windows-zh: "Microsoft YaHei", "Segoe UI", system-ui, Roboto, "Noto Sans SC",
  "Helvetica Neue", Arial, sans-serif;

/* Windows - 日文 */
--ty-font-text-windows-ja: Meiryo, "Yu Gothic UI", "Segoe UI", system-ui, Roboto,
  "Noto Sans JP", "Helvetica Neue", Arial, sans-serif;

/* 数字字体 */
--ty-font-number: "PlusJakartaSans", system-ui, "Segoe UI", Roboto,
  "Helvetica Neue", Arial, sans-serif;

/* 等宽字体 */
--ty-font-code: ui-monospace, "SFMono-Regular", "SF Mono", Menlo, Consolas,
  "Liberation Mono", monospace;
```

#### 预加载字体

| 字体 | 字重 | 格式 |
|------|------|------|
| PlusJakartaSans | Medium（500） | TTF |
| PlusJakartaSans | SemiBold（600） | TTF |
| PlusJakartaSans | Bold（700） | TTF |

### 3.2 字号系统

| Token | 值 (px) | 语义用途 |
|-------|---------|---------|
| `--ty-font-size8` | 8px | 极小标注 |
| `--ty-font-size9` | 9px | — |
| `--ty-font-size10` | 10px | 极小文字 |
| `--ty-font-size11` | 11px | — |
| `--ty-font-size12` | 12px | 辅助说明/标签 |
| `--ty-font-size13` | 13px | — |
| `--ty-font-size14` | 14px | 正文/按钮 |
| `--ty-font-size15` | 15px | — |
| `--ty-font-size16` | 16px | 大号正文 |
| `--ty-font-size17` | 17px | — |
| `--ty-font-size18` | 18px | 小标题 |
| `--ty-font-size20` | 20px | 标题/面板标题 |
| `--ty-font-size24` | 24px | 大标题 |
| `--ty-font-size30` | 30px | 页面标题 |
| `--ty-font-size32` | 32px | 大标题(强调) |
| `--ty-font-size36` | 36px | 超大标题 |
| `--ty-font-size48` | 48px | Hero 标题 |
| `--ty-font-size60` | 60px | — |
| `--ty-font-size72` | 72px | — |
| `--ty-font-size96` | 96px | — |
| `--ty-font-size128` | 128px | — |

**语义化字号映射**:

| Token | 值 | 用途 |
|-------|-----|------|
| `--ty-text-xs` | 12px | 极小 |
| `--ty-text-sm` | 14px | 小号 |
| `--ty-text-base` | 16px | 基础 |
| `--ty-text-lg` | 18px | 大号 |
| `--ty-text-xl` | 20px | 标题 |

### 3.3 字重

| 值 | 语义 |
|----|------|
| 300 | Light |
| 400 | Regular（标准） |
| 500 | Medium |
| 510 | Medium+（半粗） |
| 600 | SemiBold |
| 700 | Bold |

**基础映射**:
- `--ty-base-weight: 400`
- `--base-text-font-weight: 600`
- `--base-title-font-weight: 600`

### 3.4 行高系统

`--ty-line-height-{N}px` 支持从 1px 到 50px 的完整阶梯。

**常用语义行高**:

| Token | 值 | 用途 |
|-------|-----|------|
| `--font-base-line-height` | 26px | 基础正文行高 |
| `--ty-base-line-height` | 1.5 | 基础相对行高 |
| `--ty-base-line-height-rem` | 1.5rem | 基础行高(rem) |
| `body line-height` | 1.5715 | 全局默认行高 |

### 3.5 字间距

| Token | 值 |
|-------|-----|
| `--ty-tracking-normal` | 1px |
| `--ty-tracking-tight` | -0.025em |
| `--ty-tracking-tighter` | -0.05em |
| `--ty-tracking-wide` | +0.025em |
| `--ty-tracking-wider` | +0.05em |
| `--ty-tracking-widest` | +0.1em |

---

## 4. 间距系统

### 4.1 基础间距单位

- 基础单位（Base Size）: **16px** (`--ty-base-size`)
- 基础间距: **0.0625rem** = 1px (`--ty-base-spacing`)
- 间距体系基于 `rem` 和 `px` 混合使用

### 4.2 常用间距值

| 值 (px) | 值 (rem) | 使用场景 |
|---------|---------|---------|
| 2px | 0.125rem | 极紧凑，图标与文字间距 |
| 4px | 0.25rem | 紧凑间距，按钮内图标间距 |
| 6px | 0.375rem | 标签间距 |
| 8px | 0.5rem | 元素间小间距 |
| 10px | 0.625rem | 列表项间距 |
| 12px | 0.75rem | 组件内间距 |
| 16px | 1rem | 基准间距，卡片内边距 |
| 20px | 1.25rem | 区块间距 |
| 24px | 1.5rem | 区域间距 |
| 32px | 2rem | 大区块间距 |
| 40px | 2.5rem | 页面级间距 |

### 4.3 组件级间距 Token

| Token | 值 | 用途 |
|-------|-----|------|
| `--chat-margin` | 40px / 16px | 聊天消息间间距 |
| `--card-margin` | 16px | 卡片外边距 |
| `--chat-composer-horizontal-padding` | 40px | 输入区水平内边距 |
| `--chat-composer-horizontal-padding-total` | 80px | 输入区总水平内边距 |
| `--chat-input-visible-shell-side-gutter` | 24px / 8px | 输入框外壳间距 |
| `--chat-welcome-top-wrapper-normal-gap` | 40px | 欢迎区顶部间距 |
| `--chat-welcome-top-wrapper-temporary-gap` | 15px | 欢迎区临时间距 |
| `--chat-welcome-top-wrapper-temporary-height` | 104px | 欢迎区临时高度 |
| `--gap` | 8px | 通用栅格间距 |
| `--font-list-margin` | 8px | 列表字体间距 |
| `--font-markdown-margin` | 16px | Markdown 段落间距 |
| `--h-margin-bottom` | 8px | 标题下边距 |
| `--p-margin-bottom` | 16px | 段落下边距 |
| `--ol-li-margin` | 16px | 列表项外边距 |

---

## 5. 圆角系统

### 5.1 完整圆角阶梯

`--ty-radius-{N}` 支持 0–50px 的完整递增阶梯，步长 1px。

**常用圆角语义**:

| Token | 值 | 典型用途 |
|-------|-----|---------|
| `--ty-radius0` | 0px | 无圆角 |
| `--ty-radius2` | 2px | 极微圆角 |
| `--ty-radius4` | 4px | 微圆角，小标签 |
| `--ty-radius6` | 6px | 小输入框 |
| `--ty-radius8` | 8px | **通用圆角 — 按钮、输入框、小卡片** |
| `--ty-radius10` | 10px | 中等圆角 |
| `--ty-radius12` | 12px | 大圆角，卡片 |
| `--ty-radius13` | 13px | — |
| `--ty-radius14` | 14px | — |
| `--ty-radius16` | 16px | **超大圆角 — 主容器、对话框** |
| `--ty-radius18` | 18px | 消息气泡 |
| `--ty-radius20` | 20px | 胶囊形状 |
| `--ty-radius24` | 24px | 大胶囊 |
| `--ty-radius28` | 28px | 底部面板上圆角 |
| `--ty-radius32` | 32px | 特大圆角 |

**通用类映射**:
- `.rounded-8` → `--ty-radius8`（8px）
- `.rounded-12` → `--ty-radius12`（12px）
- `.rounded-16` → `--ty-radius16`（16px）
- `.rounded-20` → `--ty-radius20`（20px）
- `.rounded-full` → `9999px`（圆形）
- `.rounded-\[50\%\]` → `50%`（圆形/椭圆）

---

## 6. 阴影系统

### 6.1 基础阴影层级

| Token | 值 | 层级语义 |
|-------|-----|---------|
| `--ty-shadow1` | `0px 8px 16px -4px rgba(0,0,0,0.05)` | **低层** — 卡片悬浮，轻微抬高 |
| `--ty-shadow2` | `0px 12px 24px -2px rgba(0,0,0,0.05)` | **中层** — 下拉菜单，弹出面板 |
| `--ty-shadow3` | `0px 12px 36px 0px rgba(0,0,0,0.10)` | **高层** — Modal 对话框，Drawer |

### 6.2 组件级阴影

| 阴影值 | 用途 |
|--------|------|
| `0 4px 12px rgba(33,32,35,0.20)` | Toast/通知（暗色） |
| `0 2px 8px rgba(0,0,0,0.08)` | 轻阴影 — 通用元素 |
| `0 6px 10px rgba(0,0,0,0.08)` | 悬浮按钮 |
| `0 8px 16px rgba(0,0,0,0.05)` | 卡片悬浮态 |
| `0 12px 32px rgba(0,0,0,0.28)` | 强阴影 — 大模态 |
| `0 4px 8px -6px rgba(0,0,0,0.06)` | 卡片内凹阴影 |
| `4px 4px 20px 2px rgba(33,32,35,0.08)` | 特殊装饰阴影 |

### 6.3 暗色模式阴影

| 阴影值 | 用途 |
|--------|------|
| `0 12px 24px -2px rgba(0,0,0,0.05)` | 中层阴影暗色版 |
| `0 10px 40px rgba(0,0,0,0.30), 0 2px 8px rgba(0,0,0,0.20)` | 深色模式强阴影 |

---

## 7. 层级与遮罩

### 7.1 Z-Index 系统

| 层级 | 值 | 用途 |
|------|-----|------|
| 基础内容 | 0–9 | 页面内容 |
| 浮动按钮 | 99 | FAB 悬浮按钮 |
| 粘性元素 | 100 | Sticky header |
| 工具提示 | 1000–1002 | Tooltip/Popover |
| 遮罩层 | 1030–1050 | Modal mask |
| 对话框 | 1060–1100 | Modal/Dialog |
| Toast | 2000 | 轻提示 |
| 最大 | 9998–9999 | 特殊覆盖层 |
| 极限值 | 99999999 | 全屏覆盖 |

### 7.2 模糊效果

`--ty-backdrop-blur-{N}` 系统，支持 0–50px 完整阶梯。

**常用值**:
- 2px — 轻微模糊
- 4px — 菜单背景
- 8px — Modal 背景
- 12px — 毛玻璃效果
- 20px — 强毛玻璃

---

## 8. 组件规范

### 8.1 按钮 (Button)

#### 尺寸规格

| 尺寸 | 宽度 | 高度 | 字号 | 圆角 |
|------|------|------|------|------|
| 小号 | 88px (min) | 32px | 12px | 8px |
| 中号 | auto | 36px | 14px | 8px |
| 大号 | 120px | 48px | 16px | 8px |

#### 状态颜色

| 状态 | 背景色 | 文字色 | 边框 |
|------|--------|--------|------|
| **主按钮 Default** | `--ty-background-button` (`#0044FF`/`#426EFF`) | `--ty-text-white` (`#FFF`) | — |
| **主按钮 Hover** | `--ty-background-button-hover` (`#101DD1`/`#1F52FB`) | `#FFF` | — |
| **主按钮 Disabled** | `--ty-text-theme-disabled` | `--ty-text-disabled` | — |
| **次按钮 Default** | `--ty-background-primary` | `--ty-text-primary` | `--ty-line-border` |
| **次按钮 Hover** | `--ty-background-option` / `--ty-background-tag` | `--ty-text-primary` | `--ty-line-heavier` |
| **灰色按钮 Default** | 透明/白 | `--ty-text-primary` | — |
| **灰色按钮 Hover** | `--ty-background-gray-button-hover` (`#F8F8F8`/`#19191A`) | `--ty-text-primary` | — |
| **黑色按钮 Default** | `#222` / `#FAFBFF` | 自适应 | — |
| **文字按钮** | 透明 | `--ty-text-theme` | 无 |
| **危险按钮** | `--ty-red` | `#FFF` | — |

#### 交互反馈

| 行为 | 效果 |
|------|------|
| Hover | 背景色切换，可选 `scale(0.95)` 压缩 |
| Active | `scale(0.95)`，视觉下沉 |
| Disabled | `cursor: not-allowed`，文字色变灰 `--ty-text-disabled` |
| Focus-visible | `ring-line-theme` 轮廓环，`ring-offset-2` |

### 8.2 输入框 (Input & Textarea)

#### 基础样式

| 属性 | 值 |
|------|-----|
| 背景 | `--ty-background-pop` / `--ty-background-input` |
| 圆角 | 16px (textArea), 8px (通用) |
| 内边距 | `padding: 12px 16px` (通用输入), `padding: 16px 24px` (文本域) |
| 边框 | `2px solid` (通用边框色: `--ty-line-border`) |

#### 状态样式

| 状态 | 效果 |
|------|------|
| **Default** | 标准背景色 + 标准边框 |
| **Focus** | 边框色变为 `--ty-line-theme`，`box-shadow: 0 0 0 2px rgba(0,68,255,0.2)` |
| **Hover** | 边框色加深为 `--ty-line-heavier` |
| **Disabled** | 背景色变灰，`cursor: not-allowed` |
| **Error** | 边框色变为 `--ty-red` (`#FF4040`) |
| **Success** | 边框色变为 `--ty-green` |

### 8.3 卡片 (Card)

| 属性 | 值 |
|------|-----|
| 背景 | `--ty-background-capsule` (`#FFF`/`#2C2C2C`) |
| 圆角 | 8px–16px（通用 12px，语义 `--radius: 12px`） |
| 阴影 | `--ty-shadow1`（低层）或 `--ty-shadow2`（中层） |
| 内边距 | 16px–24px |
| 边距 | `--card-margin: 16px` |

**Hover 态**:
- 背景色 → `--ty-background-option` / `--ty-background-tag`
- 阴影 → `--ty-shadow2` 或提示阴影
- 边框 → `--ty-line-heavier`

### 8.4 消息气泡 (Chat Message)

| 属性 | 用户消息 | AI 消息 |
|------|---------|---------|
| 背景色 | `--ty-background-user-query` (`#EBF5FF`/`#293652`) | `--ty-background-answer-card` |
| 文字色 | `--ty-text-primary` | `--ty-text-primary` |
| 对齐 | 靠右 | 靠左 |
| 最大宽度 | 80%（消息内容），664–800px（列表） | 同左 |
| 圆角 | 8px–18px | 8px–18px |
| 间距 | `--chat-margin: 40px`（多轮对话） | 同左 |

### 8.5 侧边栏 (Sidebar)

| 属性 | 值 |
|------|-----|
| 背景 | `--ty-background-pc-sidebar` (`#F7F7F9`/`#111112`) |
| 内边距 | `16px 12px` |
| 图标尺寸 | 32px × 32px |
| 列表项高度 | 20px（文字），36px（列表行） |
| 滚动条 | 4px 宽，`--ty-line-border` 色 |

### 8.6 对话框 (Modal)

| 属性 | 值 |
|------|-----|
| 背景 | `--ty-background-pop` |
| 遮罩 | `--ty-background-overlay` / `--ty-background-mask50` |
| 圆角 | 16px–24px |
| 阴影 | `--ty-shadow3` `(0 12px 36px rgba(0,0,0,0.10))` |
| 动画 | fadeIn + scale(0.95→1) |

### 8.7 Toast / Sonner

| 属性 | 值 |
|------|-----|
| 宽度 | 320px |
| 圆角 | 6px |
| 背景 | `--ty-background-toast` (`#000`) |
| 文字色 | `--ty-text-white` |
| 偏移 | 16px |
| Z-Index | 9999 |

### 8.8 头像 (Avatar)

| 属性 | 值 |
|------|-----|
| 形状 | 圆形 (`border-radius: 50%`) |
| 尺寸 | 32px×32px（侧边栏），36px×36px（消息旁） |
| 背景 | 分角色: 用户蓝，AI 品牌紫/灰 |

---

## 9. 布局规范

### 9.1 页面整体布局

```
┌──────────────────────────────────────────────┐
│  [侧边栏 240px]  │  主内容区（flex: 1）       │
│  ┌──────────────┐ │  ┌────────────────────┐  │
│  │ Icon (32px)  │ │  │  消息列表           │  │
│  │              │ │  │  max-width: 800px   │  │
│  │ 会话列表     │ │  │  min-width: 560px   │  │
│  │              │ │  │  居中               │  │
│  │              │ │  │                    │  │
│  │              │ │  │  [输入区域]         │  │
│  └──────────────┘ │  └────────────────────┘  │
└──────────────────────────────────────────────┘
```

### 9.2 栅格与容器

| 属性 | 值 |
|------|-----|
| 基础尺寸 | `--ty-base-size: 16px` |
| 最大消息列表宽度 | `--max-message-list-width: 800px`（PC）/ 664px |
| 最小消息列表宽度 | `--min-message-list-width: 560px` / 315px（收缩） |
| 消息宽度 | `--message-content-width: 580px`（限制）/ 100vw |
| 侧边栏内边距 | `16px 12px` |
| Composer 水平内边距 | 40px（每侧） |
| 欢迎区域上间距 | 40px |

### 9.3 响应式断点 (推测)

| 断点 | 宽度 | 行为 |
|------|------|------|
| 移动端 | `≤ 768px` | 全宽消息100vw，输入框全宽，侧边栏隐藏 |
| 平板 | `769px–1024px` | 消息宽度85%，紧凑布局 |
| 桌面 | `≥ 1025px` | 800px最大宽度，标准三明治布局 |

**实际检测到的响应式类**:
- `@lt-[375px]`: 超小屏特殊适配
- `.md:*`: Tailwind md 断点（≥768px）
- `.sm:*`: Tailwind sm 断点（≥640px）
- `html[data-entry=mobile]`: 移动端入口模式
- `html[data-entry=desktop]`: 桌面端入口模式

### 9.4 宽度约束

| 值 | 用途 |
|-----|------|
| 80% | 消息气泡最大宽度 |
| 60% | 某些信息卡片宽度 |
| 664px / 800px | 消息列表容器 |
| 580px | 消息内容宽度 |
| 751px | 深度搜索模态宽度 |
| 240px | 侧边栏宽度（推定） |

---

## 10. 动效规范

### 10.1 过渡动画

| 属性 | 值 | 用途 |
|------|-----|------|
| 持续时间 | 150ms / 200ms / 300ms / 500ms | 悬停、淡入、展开 |
| 缓动函数 | `cubic-bezier(0.4, 0, 0.2, 1)` | 标准缓动（ease-in-out） |
| 缓动函数 | `cubic-bezier(0, 0, 0.2, 1)` | 淡出（ease-out） |
| 缓动函数 | `cubic-bezier(0.34, 1.56, 0.64, 1)` | 弹性进入（pop） |

### 10.2 Keyframes 动画

| 动画名 | 用途 |
|--------|------|
| `fadeIn` | 消息淡入、元素出现 |
| `fade` | 淡入淡出通用 |
| `enter` / `exit` | Modal/Popover 进出 |
| `spin` | 加载旋转 |
| `pulse` | 脉冲高亮 0.2s（发送反馈） |
| `shimmer` | Skeleton 骨架屏闪烁 |
| `skeleton-loading` | 骨架屏加载 |
| `ping` | 通知红点 |
| `loadingSpin` | 加载器 |
| `slideInFromRight` | 登录面板滑入 |

---

## 附录 A: Light/Dark 模式快速对照

| Token | Light | Dark |
|-------|-------|------|
| `--ty-background-primary` | `#FFFFFF` | `#222222` |
| `--ty-background-pc-sidebar` | `#F7F7F9` | `#111112` |
| `--ty-background-pop` | `#FFFFFF` | `#222222` |
| `--ty-background-capsule` | `#FFFFFF` | `#2C2C2C` |
| `--ty-background-option` | `#22222208` | `#FAFBFF0D` |
| `--ty-background-tag` | `#2222220F` | `#FAFBFF1F` |
| `--ty-text-primary` | `#222222` | `#FAFBFF` |
| `--ty-text-secondary` | `#666666` | `#FAFBFFB3` |
| `--ty-text-caption` | `#999999` | `#FAFBFF80` |
| `--ty-text-disabled` | `#CCCCCC` | `#FAFBFF3D` |
| `--ty-text-link` | `#003DB8` | `#4A73D8` |
| `--ty-text-theme` | `#0044FF` | `#426EFF` |
| `--ty-line-border` | `#2222220F` | `#FAFBFF1F` |
| `--ty-line-heavier` | `#2222221F` | `#FAFBFF33` |
| `--ty-line-parting` | `#22222208` | `#FAFBFF0D` |
| `--ty-background-button` | `#0044FF` | `#426EFF` |
| `--ty-background-button-hover` | `#101DD1` | `#1F52FB` |

主题切换方式: `data-theme="light"` / `data-theme="dark"`，HTML 根元素属性，Web 端默认为 `data-theme="light"`，也支持跟随系统 `data-theme="auto"`。

---

## 附录 B: 基础 Token 通用公式

```css
:root {
  --ty-base-size: 16px;
  --ty-base-spacing: 0.0625rem;   /* = 1px */
  --ty-base-radius: 0.0625rem;    /* = 1px */
  --ty-base-blur: 0.0625rem;      /* = 1px */
  --ty-base-weight: 400;
  --ty-base-line-height: 1.5;
  --ty-base-letter-spacing: 0em;
}
```

以此为基础，所有 radius/spacing/blur token 均可表示为 `N × --ty-base-*` 的整数倍。

---

> **分析方式**: 通过解析生产环境 CSS 源码 (`@ali/qianwen-web@2.12.3`) 提取所有 CSS 自定义属性及组件级样式\
> **注**: 部分值（如响应式断点）为根据代码推断，非官方文档声明
