# 校园报修平台设计体系

> **设计体系名称**：校园报修平台 · 蓝白双主题  
> **来源与风格基因**：ui-ux-pro-max（Minimalism & Swiss Style + Data-Dense Dashboard + SaaS Blue-White 色板 + Noto Sans SC）；2026-12-07 由用户确认  
> **技术栈**：Vue 3 SPA + Element Plus + Tailwind CSS + `@iconify/vue`  
> **版本**：v1.1  
> **日期**：2026-12-14（v1.0：2026-12-07）

## 目录

1. Design Token 总览
2. 色彩体系
3. 字体系统
4. 间距系统
5. 圆角系统
6. 阴影系统
7. 层级与遮罩
8. 组件规范
9. 布局规范
10. 动效规范

附录 A：Light / Dark 模式快速对照  
附录 B：基础 Token 通用公式

---

## 1. Design Token 总览

### 1.1 Token 命名空间与三层架构

项目 Token 统一使用 `--bx-` 前缀，避免与 Element Plus（`--el-`）和 Tailwind（`--tw-`）冲突。

```text
基础 Token（原始色阶 / 字号 / 间距 / 圆角 / 阴影 / 动效）
  --bx-blue-*、--bx-slate-*、--bx-green-*、--bx-amber-*、--bx-red-*、--bx-sky-*
        ↓
语义 Token（场景含义，不绑定具体色值）
  --bx-color-primary、--bx-color-bg、--bx-text-primary、--bx-border-default
        ↓
主题 Token（Light / Dark 两套取值）
  :root（Light 默认）  [data-theme="dark"]（深色覆盖）
```

规则：

- 组件只消费语义 Token，禁止在组件内写裸色值或基础色阶。
- 语义 Token 的 Light 值定义在 `:root`，Dark 值在 `[data-theme="dark"]` 覆盖；两套必须成对定义。
- 间距、圆角、模糊均基于 4px 基准派生，不出现孤立魔法数字。

### 1.2 Token 文件与消费方式

| 项 | 位置 | 说明 |
|---|---|---|
| Token 定义文件 | `repair-web/src/styles/tokens.css` | 唯一全局 Token 来源，含基础、语义与双主题覆盖 |
| Tailwind 映射 | `repair-web/tailwind.config.ts` | 将语义 Token 映射为 `bg-*`、`text-*`、`border-*` 等工具类 |
| Element Plus 覆盖 | `repair-web/src/styles/element-overrides.css` | 将 `--el-color-primary` 等映射到 `--bx-color-*` |
| 主题切换 | `document.documentElement` | `data-theme="light|dark"` + `dark` class |

Tailwind 映射约定：

```ts
// tailwind.config.ts（节选）
theme: {
  extend: {
    colors: {
      primary: 'var(--bx-color-primary)',
      surface: 'var(--bx-color-surface)',
      page: 'var(--bx-color-bg)',
      line: 'var(--bx-border-default)',
      ink: 'var(--bx-text-primary)',
      'ink-2': 'var(--bx-text-secondary)',
      muted: 'var(--bx-text-caption)',
      success: 'var(--bx-color-success)',
      warning: 'var(--bx-color-warning)',
      danger: 'var(--bx-color-danger)',
    },
    borderRadius: {
      sm: 'var(--bx-radius-sm)',
      md: 'var(--bx-radius-md)',
      lg: 'var(--bx-radius-lg)',
    },
  },
}
```

### 1.3 主题切换约定

| 项 | 约定 |
|---|---|
| 唯一开关 | `<html data-theme="light">` / `<html data-theme="dark">`，同时切换 `html.dark` 供 Element Plus 与 Tailwind `dark:` 使用 |
| 默认主题 | Light；首次访问不跟随系统，避免校内公共设备颜色突变 |
| 记忆 | 用户手动选择写入 `localStorage["bx-theme"]`，下次访问恢复 |
| 无闪烁 | 在 `<head>` 内联脚本先读 `localStorage` 并设置 `data-theme`，再加载样式 |
| 切换入口 | 顶栏右侧主题按钮，图标 `ph:moon` / `ph:sun`（`@iconify/vue`） |
| 可访问性 | 按钮提供 `aria-label="切换深色主题"` / `"切换浅色主题"`，键盘可聚焦，焦点环可见 |

---

## 2. 色彩体系

色彩来源：ui-ux-pro-max `colors.csv` 的 SaaS（General）蓝白色板，状态色取自 Incident Management 色板；深浅两套均按 WCAG 2.1 AA 校正。

### 2.1 品牌主色

| Token | Light | Dark | 用途 |
|---|---|---|---|
| `--bx-color-primary` | `#2563EB` | `#2563EB` | 主按钮、品牌标记、关键操作 |
| `--bx-color-primary-hover` | `#1D4ED8` | `#3B82F6` | 主按钮悬停 |
| `--bx-color-primary-active` | `#1E40AF` | `#1D4ED8` | 主按钮按下 |
| `--bx-color-primary-subtle` | `#EFF6FF` | `#1E3A8A` | 选中导航、轻强调底色 |
| `--bx-color-on-primary` | `#FFFFFF` | `#FFFFFF` | 主色上的文字/图标 |
| `--bx-color-secondary` | `#3B82F6` | `#3B82F6` | 次级强调、图表主序列 |
| `--bx-color-link` | `#2563EB` | `#60A5FA` | 链接、工单号 |
| `--bx-color-ring` | `rgba(37,99,235,.28)` | `rgba(96,165,250,.38)` | 键盘焦点环 |

> 主色在深色主题保持 `#2563EB` 以保证按钮白字对比度；深色下的链接与图标改用 `#60A5FA`。

### 2.2 背景色

| Token | Light | Dark | 用途 |
|---|---|---|---|
| `--bx-color-bg` | `#F8FAFC` | `#0B1220` | 页面底色 |
| `--bx-color-surface` | `#FFFFFF` | `#111827` | 卡片、面板 |
| `--bx-color-surface-header` | `#FFFFFF` | `#111827` | 顶栏 |
| `--bx-color-surface-sidebar` | `#FFFFFF` | `#111827` | 侧栏 |
| `--bx-color-surface-sunken` | `#F1F5F9` | `#0F172A` | 表头、分段控件底 |
| `--bx-color-input-bg` | `#F8FAFC` | `#0B1220` | 输入框、搜索框 |
| `--bx-color-th-bg` | `#FBFCFE` | `#0F172A` | 表格表头 |
| `--bx-color-row-hover` | `#F8FAFC` | `#16213A` | 表格行悬停 |
| `--bx-color-nav-active-bg` | `#EFF6FF` | `#1E3A8A` | 侧栏选中项 |
| `--bx-color-popover` | `#FFFFFF` | `#111827` | 下拉、浮层 |

### 2.3 文字色

| Token | Light | Dark | 用途 |
|---|---|---|---|
| `--bx-text-primary` | `#1E293B` | `#F8FAFC` | 标题、正文主信息 |
| `--bx-text-secondary` | `#475569` | `#CBD5E1` | 次要说明、表格辅助列 |
| `--bx-text-caption` | `#64748B` | `#94A3B8` | 辅助文字、时间戳 |
| `--bx-text-disabled` | `#94A3B8` | `#64748B` | 禁用态 |
| `--bx-text-on-primary` | `#FFFFFF` | `#FFFFFF` | 主色上的文字 |
| `--bx-text-link` | `#2563EB` | `#60A5FA` | 链接、可点击单号 |
| `--bx-text-inverse` | `#FFFFFF` | `#0B1220` | 深色块上的反白 |

### 2.4 边框色

| Token | Light | Dark | 用途 |
|---|---|---|---|
| `--bx-border-default` | `#E2E8F0` | `#334155` | 卡片、面板、输入框默认边框 |
| `--bx-border-strong` | `#CBD5E1` | `#475569` | 强调分割、悬停边框 |
| `--bx-border-divider` | `#F1F5F9` | `#1E293B` | 表格行、列表项分割 |
| `--bx-border-focus` | `#2563EB` | `#60A5FA` | 输入框聚焦、键盘焦点 |
| `--bx-border-danger` | `#DC2626` | `#EF4444` | 错误态边框 |

### 2.5 功能色

| 语义 | Light 前景 | Light 背景 | Dark 前景 | Dark 背景 | 用途 |
|---|---|---|---|---|---|
| Success | `#15803D` | `#DCFCE7` | `#4ADE80` | `rgba(34,197,94,.16)` | 已完成、成功提示 |
| Warning | `#B45309` | `#FEF3C7` | `#FBBF24` | `rgba(245,158,11,.16)` | 待处理、临期提醒 |
| Danger | `#B91C1C` | `#FEE2E2` | `#F87171` | `rgba(239,68,68,.16)` | 超时、错误、删除 |
| Info | `#0369A1` | `#E0F2FE` | `#60A5FA` | `rgba(59,130,246,.16)` | 处理中、说明信息 |
| Neutral | `#475569` | `#E8ECF1` | `#CBD5E1` | `rgba(148,163,184,.16)` | 待验收、无状态标签 |

功能色的实心值：

| Token | Light | Dark | 用途 |
|---|---|---|---|
| `--bx-color-success` | `#16A34A` | `#22C55E` | 进度条、成功图标 |
| `--bx-color-warning` | `#D97706` | `#F59E0B` | 进度条、警告图标 |
| `--bx-color-danger` | `#DC2626` | `#EF4444` | 进度条、危险图标 |
| `--bx-color-info` | `#0369A1` | `#38BDF8` | 信息图标、链接型提示 |

### 2.6 遮罩层

| Token | Light | Dark | 用途 |
|---|---|---|---|
| `--bx-mask-soft` | `rgba(15,23,42,.45)` | `rgba(0,0,0,.60)` | 对话框、抽屉 |
| `--bx-mask-strong` | `rgba(15,23,42,.65)` | `rgba(0,0,0,.75)` | 图片预览、强阻断浮层 |

### 2.7 Gradient 渐变

本项目未使用渐变。禁止用渐变替代层级或状态表达。

---

## 3. 字体系统

### 3.1 字体族

```css
--bx-font-sans: "Noto Sans SC", "PingFang SC", "Microsoft YaHei", "Segoe UI", system-ui, sans-serif;
--bx-font-mono: "Fira Code", "Cascadia Code", Consolas, "Courier New", monospace;
--bx-font-number: var(--bx-font-mono);
```

| 字体 | 字重 | 格式 | 来源 | 用途 |
|---|---|---|---|---|
| Noto Sans SC | 400 / 500 / 700 | WOFF2 | 可选本地打包（推断：Google Fonts 在校内网络可能不可达，MVP 优先系统字体） | 中文标题与正文 |
| PingFang SC | 系统 | 系统字体 | macOS | 中文回退 |
| Microsoft YaHei | 系统 | 系统字体 | Windows | 中文回退 |
| Fira Code | 400 / 500 / 600 | WOFF2 | 可选本地打包 | 工单号、KPI 数字、时间戳 |

> 字体加载策略：MVP 不阻塞首屏，`font-display: swap`；若后续品牌要求统一，再将 Noto Sans SC 与 Fira Code 作为静态资源随构建打包。

### 3.2 字号系统

| Token | 值(px) | 用途 |
|---|---|---|
| `--bx-text-12` | 12 | 辅助说明、标签、表头 |
| `--bx-text-13` | 13 | 表格正文、紧凑控件 |
| `--bx-text-14` | 14 | 正文、卡片标题 |
| `--bx-text-16` | 16 | 区块标题、弹窗标题 |
| `--bx-text-18` | 18 | 页面内大标题 |
| `--bx-text-20` | 20 | 页面标题 |
| `--bx-text-24` | 24 | 数据看板大数字（小） |
| `--bx-text-28` | 28 | KPI 主数字 |
| `--bx-text-32` | 32 | 看板核心指标 |

语义映射：

| 语义 | Token | 用途 |
|---|---|---|
| Caption | `--bx-text-12` | 时间、辅助说明、表头 |
| Body Small | `--bx-text-13` | 表格、表单、紧凑列表 |
| Body | `--bx-text-14` | 常规正文 |
| Title Small | `--bx-text-16` | 卡片标题、弹窗标题 |
| Title | `--bx-text-18` | 页面内分区标题 |
| Page Title | `--bx-text-20` | 页面主标题 |
| Metric | `--bx-text-28` | KPI 数字 |

### 3.3 字重

| Token | 值 | 语义 |
|---|---|---|
| `--bx-font-regular` | 400 | 正文、说明 |
| `--bx-font-medium` | 500 | 表头、按钮、表格强调 |
| `--bx-font-semibold` | 600 | 卡片标题、标签、选中项 |
| `--bx-font-bold` | 700 | 页面标题、KPI 数字 |

### 3.4 行高系统

| Token | 值 | 用途 |
|---|---|---|
| `--bx-leading-tight` | 1.4 | 标题、数字 |
| `--bx-leading-normal` | 1.5 | 正文、表格 |
| `--bx-leading-relaxed` | 1.6 | 长说明、AI 回复 |

常用语义行高：

| 场景 | 字号 | 行高 |
|---|---|---|
| 页面标题 | 20px | 28px |
| 卡片标题 | 16px | 24px |
| 正文 | 14px | 21px |
| 表格正文 | 13px | 20px |
| 辅助说明 | 12px | 18px |

### 3.5 字间距

| Token | 值 | 用途 |
|---|---|---|
| `--bx-tracking-tight` | -0.02em | 大数字、页面标题 |
| `--bx-tracking-snug` | -0.01em | 卡片标题 |
| `--bx-tracking-normal` | 0 | 正文 |
| `--bx-tracking-wide` | 0.08em | 侧栏分组标签 |

---

## 4. 间距系统

### 4.1 基础间距单位

| 项 | 值 | 说明 |
|---|---|---|
| Base Size | 4px | 所有间距的整数倍基准 |
| Base Spacing | 4px | `--bx-space-1` |
| 密度档位 | 8/10（Dense） | 管理端表格与看板紧凑；用户端表单可放宽到 16/24 |

### 4.2 常用间距值

| Token | px | rem | 使用场景 |
|---|---|---|---|
| `--bx-space-1` | 4 | 0.25 | 图标与文字、标签内微调 |
| `--bx-space-2` | 8 | 0.5 | 紧凑控件内边距、标签间距 |
| `--bx-space-3` | 12 | 0.75 | 表单控件内边距、列表项间距 |
| `--bx-space-4` | 16 | 1 | 卡片内边距、栅格间距 |
| `--bx-space-5` | 20 | 1.25 | 区块内边距 |
| `--bx-space-6` | 24 | 1.5 | 页面内边距、区块间距 |
| `--bx-space-8` | 32 | 2 | 页面大区块间距 |
| `--bx-space-10` | 40 | 2.5 | 空状态、登录页留白 |
| `--bx-space-12` | 48 | 3 | 大屏分区 |
| `--bx-space-16` | 64 | 4 | 营销/空状态页 |

### 4.3 组件级间距 Token

| Token | 值 | 用途 |
|---|---|---|
| `--bx-page-padding` | 24px | 主内容区四周内边距 |
| `--bx-card-padding` | 16px | 卡片内边距 |
| `--bx-card-gap` | 16px | 卡片之间间距 |
| `--bx-kpi-gap` | 14px | KPI 卡片间距 |
| `--bx-table-cell-x` | 14px | 表格单元格左右内边距 |
| `--bx-table-cell-y` | 10px | 表格单元格上下内边距 |
| `--bx-form-gap` | 16px | 表单项垂直间距 |
| `--bx-inline-gap` | 8px | 行内元素间距 |
| `--bx-header-height` | 56px | 顶栏高度 |
| `--bx-sidebar-width` | 240px | 侧栏宽度 |

---

## 5. 圆角系统

### 5.1 圆角阶梯

| Token | 值 | 典型用途 |
|---|---|---|
| `--bx-radius-none` | 0 | 表格单元格、分割线 |
| `--bx-radius-sm` | 6px | 标签、分段控件、小按钮 |
| `--bx-radius-md` | 8px | 按钮、输入框、下拉 |
| `--bx-radius-lg` | 12px | 卡片、对话框、面板 |
| `--bx-radius-xl` | 16px | 大面板、图片容器 |
| `--bx-radius-pill` | 999px | 状态标签、头像、开关 |

通用类映射：

| 类名 | Token | 用途 |
|---|---|---|
| `.rounded-sm` | `--bx-radius-sm` | 6px |
| `.rounded-md` | `--bx-radius-md` | 8px |
| `.rounded-lg` | `--bx-radius-lg` | 12px |
| `.rounded-full` | `--bx-radius-pill` | 胶囊 |

---

## 6. 阴影系统

### 6.1 基础阴影层级

| Token | Light | Dark | 层级语义 |
|---|---|---|---|
| `--bx-shadow-sm` | `0 1px 2px rgba(15,23,42,.06)` | `0 1px 2px rgba(0,0,0,.50)` | 卡片默认、表头吸附 |
| `--bx-shadow-md` | `0 4px 12px rgba(15,23,42,.08)` | `0 4px 12px rgba(0,0,0,.45)` | 下拉、浮层、Toast |
| `--bx-shadow-lg` | `0 12px 32px rgba(15,23,42,.12)` | `0 12px 32px rgba(0,0,0,.55)` | 对话框、抽屉 |
| `--bx-shadow-focus` | `0 0 0 3px var(--bx-color-ring)` | `0 0 0 3px var(--bx-color-ring)` | 键盘焦点 |

### 6.2 组件级阴影

| 组件 | 阴影 | 用途 |
|---|---|---|
| 卡片 / KPI | `--bx-shadow-sm` | 默认层级 |
| 顶栏 | `--bx-shadow-sm` | 滚动时与内容分层 |
| 下拉 / 气泡 | `--bx-shadow-md` | 浮于内容之上 |
| 对话框 / 抽屉 | `--bx-shadow-lg` | 最高内容层级 |
| Toast | `--bx-shadow-md` | 轻量浮层 |

### 6.3 暗色模式阴影

深色模式不使用彩色阴影；以低透明黑色叠加，配合边框区分层级。卡片必须有 `--bx-border-default`，不能只靠阴影。

---

## 7. 层级与遮罩

### 7.1 Z-Index 系统

| 层级 | 值 | 用途 |
|---|---|---|
| Base | 0 | 页面内容 |
| Sticky | 10 | 吸顶表头、吸底操作栏 |
| Dropdown | 30 | 下拉、日期选择、气泡 |
| Overlay | 40 | 遮罩 |
| Modal | 50 | 对话框、抽屉 |
| Toast | 60 | 全局提示 |
| Tooltip | 70 | 悬浮说明 |

### 7.2 模糊效果

| Token | 值 | 场景 |
|---|---|---|
| `--bx-blur-none` | 0 | 默认 |
| `--bx-blur-sm` | 4px | 轻量浮层背景 |
| `--bx-blur-md` | 8px | 对话框遮罩后的内容 |
| `--bx-blur-lg` | 12px | 图片预览背景 |

模糊只用于浮层与遮罩，不用于正文区域。

---

## 8. 组件规范

图标统一来自 `@iconify/vue`，使用 Phosphor 集合（`ph:*`），线性风格、`currentColor`、默认 1.5px 视觉粗细；尺寸 Token：`--bx-icon-sm: 16px`、`--bx-icon-md: 18px`、`--bx-icon-lg: 20px`、`--bx-icon-xl: 24px`。禁止 Emoji 作为图标。

### 8.1 Button

尺寸规格：

| 尺寸 | 高度 | 左右内边距 | 字号 | 圆角 | 用途 |
|---|---|---|---|---|---|
| Small | 28px | 10px | 12px | 6px | 表格行内操作 |
| Medium | 34px | 14px | 13px | 8px | 默认按钮 |
| Large | 40px | 18px | 14px | 8px | 表单主操作 |

状态颜色：

| 状态 | 主按钮背景 | 主按钮文字 | 次按钮背景 | 次按钮文字 | 边框 |
|---|---|---|---|---|---|
| Default | `--bx-color-primary` | `--bx-color-on-primary` | `--bx-color-surface` | `--bx-text-primary` | `--bx-border-default` |
| Hover | `--bx-color-primary-hover` | `--bx-color-on-primary` | `--bx-color-bg` | `--bx-text-primary` | `--bx-border-strong` |
| Active | `--bx-color-primary-active` | `--bx-color-on-primary` | `--bx-color-surface-sunken` | `--bx-text-primary` | `--bx-border-strong` |
| Disabled | `--bx-color-primary` 40% | `--bx-text-on-primary` | `--bx-color-surface` | `--bx-text-disabled` | `--bx-border-default` |
| Focus-visible | 同 Default + `--bx-shadow-focus` | 同 Default | 同 Default + `--bx-shadow-focus` | 同 Default | `--bx-border-focus` |

交互反馈：

| 状态 | 效果 |
|---|---|
| Hover | 背景过渡 150ms，`cursor: pointer` |
| Active | 背景加深，无位移 |
| Disabled | `cursor: not-allowed`，不触发点击 |
| Focus-visible | 3px 焦点环，仅键盘可见 |
| Loading | 左侧 16px 旋转图标，文字保持不变，按钮禁用 |

### 8.2 Input / Select / Textarea

尺寸规格：

| 控件 | 高度 | 内边距 | 字号 | 圆角 |
|---|---|---|---|---|
| Input / Select | 34px | 0 12px | 13px | 8px |
| Textarea | 最小 88px | 10px 12px | 13px | 8px |
| 搜索框 | 34px | 0 12px | 13px | 8px |

状态颜色：

| 状态 | 背景 | 文字 | 边框 | 说明 |
|---|---|---|---|---|
| Default | `--bx-color-input-bg` | `--bx-text-primary` | `--bx-border-input` | 占位符 `--bx-text-caption` |
| Hover | `--bx-color-input-bg` | `--bx-text-primary` | `--bx-border-input-hover` | — |
| Focus | `--bx-color-surface` | `--bx-text-primary` | `--bx-border-focus` | 外圈 `--bx-shadow-focus` |
| Error | `--bx-color-surface` | `--bx-text-primary` | `--bx-border-danger` | 下方 12px 错误文案 |
| Success | `--bx-color-surface` | `--bx-text-primary` | `--bx-color-success` | 校验通过 |
| Disabled | `--bx-color-surface-sunken` | `--bx-text-disabled` | `--bx-border-default` | 不响应输入 |

交互反馈：

| 状态 | 效果 |
|---|---|
| Focus | 边框变蓝 + 3px 焦点环，200ms |
| Error | 边框变红，错误文案与图标同时出现，不仅靠颜色 |
| Disabled | 降低对比度，`cursor: not-allowed` |
| 清除按钮 | 仅在有值时出现，点击后聚焦输入框 |

### 8.3 Card

尺寸规格：

| 项 | 值 | 说明 |
|---|---|---|
| 内边距 | 16px | 内容卡片 |
| 圆角 | 12px | `--bx-radius-lg` |
| 边框 | 1px `--bx-border-default` | 必须保留 |
| 阴影 | `--bx-shadow-sm` | 默认层级 |
| 卡片间距 | 16px | 栅格 gap |

状态颜色：

| 状态 | 背景 | 边框 | 说明 |
|---|---|---|---|
| Default | `--bx-color-surface` | `--bx-border-default` | 静态卡片 |
| Hover | `--bx-color-surface` | `--bx-border-strong` | 仅可点击卡片 |
| Selected | `--bx-color-surface` | `--bx-color-primary` | 选中态加 1px 主色边框 |
| Disabled | `--bx-color-surface-sunken` | `--bx-border-default` | 内容置灰 |

交互反馈：

| 状态 | 效果 |
|---|---|
| 可点击 | Hover 边框加深 + `cursor: pointer` |
| 不可点击 | 不出现悬停反馈 |
| 选中 | 主色边框，不加阴影 |

### 8.4 Table

尺寸规格：

| 项 | 值 | 说明 |
|---|---|---|
| 表头高度 | 36px | 吸顶时保持 |
| 行高 | 40px（紧凑）/ 44px（标准） | 管理端默认 40px |
| 单元格内边距 | 10px 14px | `--bx-table-cell-y/x` |
| 字号 | 13px | 数字列用等宽字体 |
| 分割线 | 1px `--bx-border-divider` | 仅行间，不画竖线 |

状态颜色：

| 状态 | 背景 | 文字 | 说明 |
|---|---|---|---|
| Default | `--bx-color-surface` | `--bx-text-primary` | 常规行 |
| Hover | `--bx-color-row-hover` | `--bx-text-primary` | 整行悬停 |
| Selected | `--bx-color-primary-subtle` | `--bx-text-primary` | 多选选中 |
| Sorted | 同 Default | 排序列表头 `--bx-color-primary` | 排序箭头同色 |
| Empty | `--bx-color-surface` | `--bx-text-caption` | 空状态占位 |

交互反馈：

| 状态 | 效果 |
|---|---|
| 行悬停 | 背景过渡 120ms，不位移 |
| 排序 | 点击表头切换升/降序，箭头方向同步 |
| 选择 | 复选框选中，行背景变浅蓝 |
| 加载 | 表体显示骨架行，表头保持可见 |

### 8.5 Tag / Status Badge

尺寸规格：

| 尺寸 | 高度 | 左右内边距 | 字号 | 圆角 |
|---|---|---|---|---|
| Small | 20px | 6px | 11px | 999px |
| Medium | 22px | 8px | 11px | 999px |

状态颜色：

| 类型 | 前景 | 背景 | 用途 |
|---|---|---|---|
| Success | `--bx-color-success-fg` | `--bx-color-success-bg` | 已完成 |
| Warning | `--bx-color-warning-fg` | `--bx-color-warning-bg` | 已派单、临期 |
| Danger | `--bx-color-danger-fg` | `--bx-color-danger-bg` | 已超时、错误 |
| Info | `--bx-color-info-fg` | `--bx-color-info-bg` | 处理中 |
| Neutral | `--bx-color-neutral-fg` | `--bx-color-neutral-bg` | 待验收、无状态 |

交互反馈：

| 状态 | 效果 |
|---|---|
| 静态标签 | 无悬停、无指针 |
| 可点击标签 | Hover 降低 8% 透明度，`cursor: pointer` |
| 状态变化 | 颜色与文字同时变化，不仅靠颜色 |

### 8.6 Tabs

尺寸规格：

| 项 | 值 |
|---|---|
| 容器高度 | 34px |
| 标签内边距 | 4px 10px |
| 字号 | 12px |
| 圆角 | 6px |

状态颜色：

| 状态 | 背景 | 文字 | 说明 |
|---|---|---|---|
| Default | `--bx-color-bg` | `--bx-text-caption` | 分段容器底 |
| Hover | `--bx-color-bg` | `--bx-text-secondary` | — |
| Active | `--bx-color-surface` | `--bx-text-primary` | 白底 + 轻阴影 |
| Disabled | `--bx-color-bg` | `--bx-text-disabled` | 不可切换 |

交互反馈：

| 状态 | 效果 |
|---|---|
| 切换 | 200ms 背景与文字过渡 |
| 键盘 | 左右方向键切换，焦点环可见 |
| 内容 | 切换不改变布局高度，避免跳动 |

### 8.7 Sidebar Nav

尺寸规格：

| 项 | 值 |
|---|---|
| 侧栏宽度 | 240px |
| 导航项高度 | 36px |
| 图标 | 18px |
| 项间距 | 4px |
| 分组标签 | 11px / 0.08em |

状态颜色：

| 状态 | 背景 | 文字 | 说明 |
|---|---|---|---|
| Default | `--bx-color-surface-sidebar` | `--bx-text-secondary` | 常规项 |
| Hover | `--bx-color-bg` | `--bx-text-primary` | — |
| Active | `--bx-color-nav-active-bg` | `--bx-color-link` | 当前页 |
| Disabled | 透明 | `--bx-text-disabled` | 无权限项 |

交互反馈：

| 状态 | 效果 |
|---|---|
| Hover | 背景 150ms |
| Active | 左侧无竖条，靠底色与文字色区分 |
| 折叠 | 仅图标模式保留 48px 宽度，Tooltip 显示名称 |

### 8.8 Dialog

尺寸规格：

| 尺寸 | 宽度 | 圆角 | 内边距 | 用途 |
|---|---|---|---|---|
| Small | 400px | 12px | 20px | 确认、简单表单 |
| Medium | 560px | 12px | 24px | 常规表单 |
| Large | 760px | 12px | 24px | 详情、批量操作 |

状态颜色：

| 区域 | 背景 | 文字 | 边框 |
|---|---|---|---|
| Header | `--bx-color-surface` | `--bx-text-primary` | `--bx-border-divider` |
| Body | `--bx-color-surface` | `--bx-text-primary` | — |
| Footer | `--bx-color-surface` | `--bx-text-secondary` | `--bx-border-divider` |
| Overlay | `--bx-mask-soft` | — | — |

交互反馈：

| 状态 | 效果 |
|---|---|
| 打开 | 200ms 淡入 + 轻微上移 8px |
| 关闭 | 150ms 淡出 |
| 焦点 | 打开后焦点移入对话框，Esc 关闭 |
| 滚动 | 内容区滚动，Header/Footer 固定 |

### 8.9 Toast

尺寸规格：

| 项 | 值 |
|---|---|
| 宽度 | 360px |
| 内边距 | 12px 14px |
| 圆角 | 8px |
| 字号 | 13px |
| 图标 | 18px |

状态颜色：

| 类型 | 背景 | 文字 | 图标 |
|---|---|---|---|
| Success | `--bx-color-surface` | `--bx-text-primary` | `--bx-color-success` |
| Warning | `--bx-color-surface` | `--bx-text-primary` | `--bx-color-warning` |
| Error | `--bx-color-surface` | `--bx-text-primary` | `--bx-color-danger` |
| Info | `--bx-color-surface` | `--bx-text-primary` | `--bx-color-info` |

交互反馈：

| 状态 | 效果 |
|---|---|
| 出现 | 200ms 从顶部滑入 12px + 淡入 |
| 消失 | 3s 后自动淡出，悬停暂停计时 |
| 关闭 | 右上角关闭按钮，键盘可操作 |
| 堆叠 | 最多 3 条，向下堆叠 12px 间距 |

### 8.10 Theme Toggle

尺寸规格：

| 项 | 值 |
|---|---|
| 按钮 | 34px × 34px |
| 圆角 | 8px |
| 图标 | 18px |
| 边框 | 1px `--bx-border-default` |

状态颜色：

| 状态 | 背景 | 图标 | 边框 |
|---|---|---|---|
| Light 模式 | `--bx-color-surface` | `--bx-text-secondary`（月亮） | `--bx-border-default` |
| Dark 模式 | `--bx-color-surface` | `--bx-text-secondary`（太阳） | `--bx-border-default` |
| Hover | `--bx-color-surface` | `--bx-text-primary` | `--bx-border-strong` |
| Focus-visible | 同 Hover + `--bx-shadow-focus` | `--bx-text-primary` | `--bx-border-focus` |

交互反馈：

| 状态 | 效果 |
|---|---|
| 点击 | 切换 `data-theme` 与 `html.dark`，200ms 颜色过渡 |
| 记忆 | 写入 `localStorage["bx-theme"]` |
| 无障碍 | `aria-label` 随状态切换为“切换深色主题/切换浅色主题” |
| 图标 | `@iconify/vue` 的 `ph:moon` / `ph:sun`，不使用 Emoji |

### 8.11 Timeline

尺寸规格：

| 项 | 值 |
|---|---|
| 节点圆点 | 8px |
| 连接线 | 1px |
| 节点间距 | 12px |
| 时间字号 | 12px |
| 内容字号 | 13px |

状态颜色：

| 状态 | 圆点 | 连接线 | 文字 |
|---|---|---|---|
| Completed | `--bx-color-success` | `--bx-border-default` | `--bx-text-secondary` |
| Current | `--bx-color-primary` | `--bx-border-default` | `--bx-text-primary` |
| Pending | `--bx-border-strong` | `--bx-border-default` | `--bx-text-caption` |

交互反馈：

| 状态 | 效果 |
|---|---|
| 悬停节点 | 圆点放大 1.2 倍，120ms |
| 长内容 | 内容换行，不截断关键信息 |
| 新事件 | 顶部插入时 200ms 淡入 |

### 8.12 Upload

尺寸规格：

| 项 | 值 |
|---|---|
| 拖拽区高度 | 120px |
| 圆角 | 12px |
| 边框 | 1px 虚线 `--bx-border-default` |
| 图标 | 24px |
| 说明字号 | 12px |

状态颜色：

| 状态 | 背景 | 边框 | 文字 |
|---|---|---|---|
| Default | `--bx-color-bg` | `--bx-border-default` | `--bx-text-caption` |
| Hover | `--bx-color-primary-subtle` | `--bx-border-strong` | `--bx-text-secondary` |
| Drag-over | `--bx-color-primary-subtle` | `--bx-color-primary` | `--bx-text-primary` |
| Error | `--bx-color-surface` | `--bx-border-danger` | `--bx-color-danger-fg` |
| Disabled | `--bx-color-surface-sunken` | `--bx-border-default` | `--bx-text-disabled` |

交互反馈：

| 状态 | 效果 |
|---|---|
| 拖入 | 边框变主色，背景变浅蓝 |
| 上传中 | 文件项显示进度条，可取消 |
| 失败 | 文件项红色边框 + 重试按钮 |
| 预览 | 图片缩略图 48×48，点击放大 |

### 8.13 AI Chat Bubble

尺寸规格：

| 项 | 值 |
|---|---|
| 最大宽度 | 72% |
| 内边距 | 10px 12px |
| 圆角 | 12px（气泡内侧 4px） |
| 字号 | 13px |
| 行高 | 1.6 |

状态颜色：

| 角色/状态 | 背景 | 文字 | 说明 |
|---|---|---|---|
| 用户气泡 | `--bx-color-primary` | `--bx-color-on-primary` | 右对齐 |
| 助手气泡 | `--bx-color-surface` | `--bx-text-primary` | 左对齐，带边框 |
| 引用/来源 | `--bx-color-primary-subtle` | `--bx-text-secondary` | FAQ 引用块 |
| 降级提示 | `--bx-color-warning-bg` | `--bx-color-warning-fg` | `degraded=true` 时显示下一步 |
| 错误 | `--bx-color-danger-bg` | `--bx-color-danger-fg` | 带重试按钮 |

交互反馈：

| 状态 | 效果 |
|---|---|
| 流式输出 | 光标闪烁，停止按钮可用 |
| 完成 | 显示复制、重新生成、转报修入口 |
| 降级 | 明确提示“AI 暂不可用”与替代路径，不静默失败 |
| 滚动 | 新消息自动滚动到底部，用户上滑后暂停 |

### 8.14 Avatar

尺寸规格：

| 尺寸 | 直径 | 字号 | 用途 |
|---|---|---|---|
| Small | 24px | 11px | 表格、列表 |
| Medium | 32px | 12px | 顶栏、评论 |
| Large | 40px | 14px | 个人中心 |

状态颜色：

| 状态 | 背景 | 文字 |
|---|---|---|
| 有头像 | 透明（图片） | — |
| 无头像 | `--bx-color-primary` | `--bx-color-on-primary` |
| 离线 | `--bx-color-surface-sunken` | `--bx-text-caption` |

交互反馈：

| 状态 | 效果 |
|---|---|
| Hover | 可点击时显示 1px 主色描边 |
| 无头像 | 显示姓名首字，不生成随机颜色 |

### 8.15 Empty / Loading / Error

| 状态 | 视觉 | 文案与操作 |
|---|---|---|
| Empty | 48px 线性图标 + 12px 辅助文字 | “暂无数据”，可附主操作按钮 |
| Loading | 骨架屏（表格 5 行）或 20px 旋转图标 | 超过 300ms 才显示，避免闪烁 |
| Error | 24px 警示图标 + 13px 说明 | 说明原因 + “重试”按钮 + `traceId`（如有） |
| Degraded | 警告色提示条 | 说明降级原因 + 下一步入口，不隐藏功能 |

---

## 9. 布局规范

### 9.1 全局布局基础

端与基准：

| 端 | 基准 | 说明 |
|---|---|---|
| 用户端 | 移动优先 390px | 48px 顶栏 + 单列内容 + 56px 底部 Tab + 88px 固定操作栏；≥768px 切桌面顶栏与两栏 |
| 维修工端 | 移动优先 390px | 现场任务列表与处理；≥768px 增强为表格/双栏 |
| 管理端 | 桌面优先 1366px | 240px 侧栏 + 56px 顶栏；<1024px 侧栏折叠 |

栅格与容器：

| 项 | 值 | 说明 |
|---|---|---|
| 用户端移动 | 单列，左右 16px | 内容宽度 = 视口 − 32px |
| 用户端桌面 | 最大 1080px；700px + 312px | 12 列，20px 间距 |
| 管理端 | 12 列，最大 1440px | 侧栏 240px + 内容区 24px 内边距 |
| 顶栏 | 移动 48px；桌面 56px | 移动端返回/标题/主题；桌面端导航/搜索/通知/头像 |
| 侧栏 | 240px | 管理端固定；折叠 48px |
| 卡片间距 | 用户端 12px；管理端 16px | KPI 间距 14px |

响应式断点：

| 断点 | 宽度 | 布局行为 |
|---|---|---|
| Mobile | < 768px | 用户/维修工：单列 + 底部 Tab + 固定操作栏；管理端：侧栏抽屉、表格横向滚动 |
| Tablet | 768–1023px | 用户/维修工：桌面顶栏与两栏或表格；管理端：侧栏折叠、KPI 两列 |
| Desktop | 1024–1439px | 管理端完整侧栏、KPI 四列、内容主次两栏 |
| Wide | ≥ 1440px | 内容最大 1440px 居中，留白增加 |

宽度约束：

| 值 | 用途 |
|---|---|
| 320px | 最小支持宽度 |
| 390px | 用户端移动基准 |
| 720px | 表单/详情页最大阅读宽度 |
| 768px | 用户端切换到桌面布局 |
| 960px | 中等内容区 |
| 1080px | 用户端桌面最大内容宽度 |
| 1200px | 看板内容区 |
| 1440px | 管理端全局最大内容宽度 |

移动端硬约束：

- 可点击目标 ≥44×44px；图标按钮视觉 20–24px，热区扩展到 44px。
- 固定栏高度：底部 Tab 56px，操作栏 88px；内容区底部预留 160px，避免被固定栏遮挡。
- iOS 安全区：固定栏使用 `env(safe-area-inset-bottom)` 增加内边距。
- 移动端不出现横向滚动；表格改为卡片或横向滚动容器，禁止撑破视口。

### 9.2 页面布局档案

#### 9.2.1 用户提交报修（`/user/report`）

覆盖：REQ-report-01、REQ-file-01、REQ-assistant-01；AC-report-01..04、AC-file-01..03、AC-assistant-03；报修、文件上传、诊断接口。

**页面整体布局（移动 390px 基准）**

```text
┌──────────────────────────────────────┐
│ ←        提交报修              ☾      │ 48
├──────────────────────────────────────┤
│ [✦ AI 帮我填  Beta            >]     │
│ ┌──────────────────────────────────┐ │
│ │ 故障信息                         │ │
│ │ 故障分类 *            [照明  v]  │ │
│ │ 位置 *      [图书馆 v] [3F 西侧] │ │
│ │ 优先级 *    [低][普通][紧急]     │ │
│ │ 标题（选填）        [          ] │ │
│ │ 故障描述 *          [          ] │ │
│ │                    27 / 1000     │ │
│ │ 现场照片/视频  [图1][图2][＋]    │ │
│ │ 安全提示条                       │ │
│ └──────────────────────────────────┘ │
├──────────────────────────────────────┤
│ ⏱ 预计 SLA：紧急 · 4 小时内响应      │ 88
│ [          提交报修          ]       │
├──────────────────────────────────────┤
│  首页      报修      工单      我的  │ 56
└──────────────────────────────────────┘
```

**栅格与容器**

- 移动：单列，左右 16px；卡片内边距 16px；字段间距 14px；位置字段两列（楼栋 + 房间）。
- 桌面 ≥768px：内容最大 1080px；左表单 700px + 右栏 312px；间距 20px；顶部导航替代底部 Tab。
- AI 入口：移动端在表单上方，点击打开底部抽屉；桌面端为右栏卡片。

**断点行为**

| 断点 | 行为 |
|---|---|
| <768px | 顶栏 48px；单列；AI 底部抽屉；固定 SLA/提交栏 88px + Tab 56px；内容可滚动 |
| 768–1023px | 顶栏 56px + 顶部导航；两栏；AI 卡片右栏；底部 Tab 隐藏 |
| ≥1024px | 桌面两栏，内容最大 1080px；右栏 312px |
| 深色模式 | 同布局，仅切换 Token；不改间距、层级与信息顺序 |

**宽度约束**

- 320px 最小；390px 移动基准；768px 切换两栏；1080px 最大内容；表单 700px；右栏 312px。

**交互与状态**

- AI 预填：诊断中显示骨架/流式；失败显示降级提示 + `traceId`，不阻塞手动提交；应用预填后相关字段高亮 1.5s。
- 校验：分类/位置必填；描述 1–1000 字；附件 ≤3 个、单个 ≤5MB；错误就地展示。
- 提交：按钮 loading 且禁用重复提交；成功弹窗展示工单号、SLA 与“查看详情”；失败 Toast 带 `traceId`。
- 状态：无附件显示上传占位；AI 不可用显示降级条；深色切换记忆 `localStorage["bx-theme"]`。

#### 9.2.2 维修工任务（`/worker/tasks`）

覆盖：REQ-task-01、REQ-inventory-01、REQ-progress-01；AC-task-01..03、AC-inventory-01/02；任务、库存接口。

**页面整体布局（移动 390px 基准）**

```text
┌──────────────────────────────────────┐
│ 任务                            ⌕  ◉ │
│ ● 在岗中   今日 3 单                 │
├──────────────────────────────────────┤
│ [已派单 3] [进行中 2] [待确认 1]      │
│ 今天                            筛选  │
│ ┌──────────────────────────────────┐ │
│ │▌宿舍 5 号楼热水管道漏水         >│ │
│ │  5 号楼 302 · 王同学             │ │
│ │  剩余 12 分钟                    │ │
│ ├──────────────────────────────────┤ │
│ │▌实验楼 A 区网络无法连接         >│ │
│ │  实验楼 A-205 · 刘老师           │ │
│ │  剩余 6 小时                     │ │
│ ├──────────────────────────────────┤ │
│ │▌教学楼 B 座门锁损坏             >│ │
│ │  教学楼 B-101 · 赵同学           │ │
│ │  等待用户验收                    │ │
│ └──────────────────────────────────┘ │
├──────────────────────────────────────┤
│  任务       库存       通知       我的│
└──────────────────────────────────────┘
```

**栅格与容器**

- 移动：单列，左右 16px；列表容器白底、12px 圆角、1px 边框；行最小高度 78px，内边距 14/16px。
- 行内：左侧 3px 状态条（红=紧急、蓝=进行中、琥珀=待确认），中间标题 15px/600、元数据 12px、SLA 12px，右侧 chevron；分隔线内缩 16px。
- 顶栏：大标题「任务」26px/700；副标题为在岗 chip + 今日单量；右侧仅搜索与头像；主题切换移到「我的」。

**断点行为**

| 断点 | 行为 |
|---|---|
| <768px | 单列行式列表；底部 4 tab（任务/库存/通知/我的）；点击行进入详情 |
| 768–1023px | 列表 + 右侧详情分栏；底部 Tab 隐藏，顶部导航；行内可显示更多元数据 |
| ≥1024px | 列表 + 详情双栏，列表宽 360–400px；表格化任务列表可选 |
| 深色模式 | 同布局，仅切换 Token；状态条与 SLA 颜色同步 |

**宽度约束**

- 320px 最小；390px 移动基准；768px 切换分栏；1080px 最大内容；列表行不得横向滚动。

**交互与状态**

- 在岗 chip 点击打开底部确认面板（在岗/离岗，说明影响自动派单），不占大卡。
- 状态分段切换只筛选列表；计数用 11px 小徽标，不做 KPI 卡。
- 点击行进入 `/tickets/:id`；详情页提供完成、退回、申请转派/协办、领用、聊天；列表不放大按钮。
- 列表支持下拉刷新、骨架屏、空状态（“今天没有任务”）；SLA 超时行红色状态条 + 剩余时间红字。
- 滑动操作可选：左滑“更多”（转派/协办），右滑“退回”；不作为唯一入口。
- 主题切换在「我的」设置中，使用 `localStorage["bx-theme"]` 记忆。

#### 9.2.3 运维工作台（`/admin/dashboard`）

覆盖：REQ-dashboard-01、REQ-sla-01；AC-dashboard-01..03、AC-sla-01..03；看板、SLA 接口。

**页面整体布局（桌面 1440px 基准）**

```text
┌────────┬──────────────────────────────────────────────────┐
│ 侧栏   │ 顶栏 56：搜索 / 通知 / 主题 / 头像                 │
│ 240    ├──────────────────────────────────────────────────┤
│        │ 运维工作台   时间范围  导出                       │
│        │ [待派单][处理中][待确认][今日完成][SLA 超时]      │
│        │ ┌──────────────────┬─────────────┬─────────────┐ │
│        │ │ 30 天工单趋势     │ 故障分类分布 │ SLA 风险    │ │
│        │ ├──────────────────┴─────────────┤ 库存预警    │ │
│        │ │ 最近工单表                      │ 待回访      │ │
│        │ └────────────────────────────────┴─────────────┘ │
└────────┴──────────────────────────────────────────────────┘
```

**栅格与容器**

- 管理端 Shell：侧栏 240px + 顶栏 56px；内容区 24px 内边距；12 列栅格。
- 主区：KPI 5 列；图表行 1.65fr + 1fr；最近工单表占满主区宽度；右侧栏固定 340px。
- 卡片：白底、12px 圆角、1px 边框、`--bx-shadow-sm`；表格行高 40px；图表使用 ECharts（架构技术栈）。
- 右侧栏：SLA 风险（带进度条）、库存预警（库存/阈值）、待回访（评分 ≤3）。

**断点行为**

| 断点 | 行为 |
|---|---|
| ≥1440px | 最大内容 1440px；侧栏 240px；KPI 5 列；主区 + 340px 右栏 |
| 1024–1439px | 侧栏 240px；KPI 5 列；图表 1.4fr + 1fr；右栏 320px |
| 768–1023px | 侧栏折叠 48px；KPI 2 列；图表纵向堆叠；右栏移到主区下方 |
| <768px | 管理端非主要场景；单列、表格横向滚动、筛选收进抽屉 |

**宽度约束**

- 1440px 最大内容；340px 右栏；240px 侧栏；表格最小宽度 720px；图表卡片最小高度 220px。

**交互与状态**

- 时间范围（近 7/30/90 天）与筛选（分类/楼栋/维修工）联动 KPI、图表与表格；导出只导出当前筛选数据。
- KPI 点击跳转到对应状态工单列表；SLA 风险点击进入工单详情；库存预警/待回访跳转对应页面。
- 图表 hover 显示 tooltip；数据 60 秒自动刷新，刷新时保留当前筛选与滚动位置。
- 加载：KPI/图表骨架屏；空状态：“当前筛选无数据”+ 重置筛选；错误：卡片级重试 + `traceId`。
- 深色模式：同布局，图表使用暗色坐标轴与网格；主题切换记忆 `localStorage["bx-theme"]`。

#### 9.2.4 登录（`/login`）

覆盖：REQ-auth-01；AC-auth-01、AC-auth-02；API-auth-01。

**页面整体布局（桌面 1440px 基准）**

```text
┌───────────────────────────────┬──────────────────────────────┐
│ 品牌区 45%（最小 420px）       │ 表单区 55%（页面底色）        │
│ 背景 --bx-color-primary-subtle │                              │
│                               │      ┌──────────────────┐    │
│  ◆ 校园报修平台               │      │ 登录              │    │
│    报修 · 派单 · 追踪一体化    │      │ 用户名 [________] │    │
│                               │      │ 密码   [________] │    │
│  ✓ 进度实时可见               │      │ [     登 录     ] │    │
│  ✓ 超时自动升级               │      │ 首次登录需修改密码 │    │
│  ✓ 验收评价闭环               │      └──────────────────┘    │
│                               │                              │
│  校园报修平台 · 后勤保障处     │                              │
└───────────────────────────────┴──────────────────────────────┘
```

**移动 <768px**

```text
┌──────────────────────────┐
│ ◆ 校园报修平台            │ 48px 品牌条（primary-subtle 底）
├──────────────────────────┤
│  ┌────────────────────┐  │
│  │ 登录                │  │
│  │ 用户名 [__________] │  │
│  │ 密码   [__________] │  │
│  │ [      登 录      ] │  │
│  │ 首次登录需修改密码   │  │
│  └────────────────────┘  │
└──────────────────────────┘
```

**栅格与容器**

- ≥1024px：双栏 `minmax(420px, 45%) 1fr`；品牌区左内边距 48px、内容最大宽 520px、纵向居中；表单区居中承载 400px 卡片。
- 卡片：白底、`--bx-radius-lg`、1px `--bx-border-default`、`--bx-shadow-sm`、内边距 32px（`--bx-space-8`）。
- 品牌标记：32px 方块、`--bx-radius-md`、`--bx-color-primary` 底 + 20px 白色 `ph:buildings` 图标；名称 24px/700。
- 卖点行：20px 图标（`ph:eye`、`ph:timer`、`ph:seal-check`）+ 13px 文字，行距 12px。
- 表单：标题 20px/700；说明 13px `--bx-text-secondary`；字段标签 13px/500；控件高度 40px；主按钮 Large 40px 全宽。

**断点行为**

| 断点 | 行为 |
|---|---|
| <768px | 品牌区收为 48px 顶部条（标记 20px + 名称 16px/600）；表单卡片宽 = 视口 − 32px，垂直居中偏上（上留白 40px） |
| 768–1023px | 品牌区 380px、表单区自适应；卡片 360px；卖点文字保持可见 |
| ≥1024px | 双栏 45%/55%；品牌内容最大 520px；卡片 400px |
| ≥1440px | 双栏比例不变，品牌内容与卡片均居中，额外留白留在表单区两侧 |
| 深色模式 | 同布局，仅切换 Token；品牌区用 Dark 的 `--bx-color-primary-subtle` |

**宽度约束**

- 320px 最小；400px 表单卡片；420px 品牌区最小；45% 品牌区比例；520px 品牌内容最大宽。

**交互与状态**

- 登录失败：卡片内 `role="alert"` 错误条（`--bx-color-danger-bg` 底 + 18px `ph:warning-circle` + 13px 文案），不使用只靠颜色的提示；文案统一为“用户名或密码错误”。
- 提交中：主按钮 loading 且禁用重复提交；输入框保持可读。
- 首登未改密：登录成功后由路由守卫跳 `/change-password`，不在登录页加额外提示层。
- 键盘：Tab 顺序为用户名 → 密码 → 登录；焦点环使用 `--bx-shadow-focus`；回车提交。
- 深色切换记忆 `localStorage["bx-theme"]`；登录页不放置主题开关。

#### 9.2.5 首登改密（`/change-password`）

覆盖：AC-auth-05、AC-auth-06；API-auth-05。

**页面整体布局（复用登录外壳）**

```text
┌───────────────────────────────┬──────────────────────────────┐
│ 品牌区（同 9.2.4）             │  ┌──────────────────────┐    │
│  ◆ 校园报修平台               │  │ 修改初始密码          │    │
│    首次登录 · 设置新密码       │  │ 当前密码 [________]  │    │
│                               │  │ 新密码   [________]  │    │
│  ✓ 初始密码仅本次登录有效      │  │ 确认新密码[________]  │    │
│  ✓ 修改后其他设备自动退出      │  │ 8–64 位，至少三类字符 │    │
│  ✓ 新密码至少包含三类字符      │  │ [   保存并进入     ] │    │
│                               │  └──────────────────────┘    │
└───────────────────────────────┴──────────────────────────────┘
```

**栅格与容器**

- 双栏比例、卡片尺寸、内边距与 9.2.4 相同；表单字段 3 个，字段间距 16px（`--bx-form-gap`）。
- 密码规则提示：12px `--bx-text-caption`，位于确认密码下方、主按钮上方，不做折叠。

**断点行为**

| 断点 | 行为 |
|---|---|
| <768px | 品牌条同 9.2.4；3 个字段单列；卡片宽度 = 视口 − 32px |
| ≥768px | 与登录页一致的双栏；卡片 400px |
| 深色模式 | 同布局，仅切换 Token |

**宽度约束**

- 320px 最小；400px 卡片；品牌区与表单区约束同 9.2.4。

**交互与状态**

- 字段校验：三个字段必填；新密码 8–64 位、至少三类字符、不等于用户名、不等于当前密码；确认密码需一致；错误就地显示在字段下方。
- 提交：按钮 loading 并禁用重复提交；成功后跳到 `/`；旧 token 立即失效，当前会话使用返回的新 token。
- 错误：当前密码错误显示卡片内错误条（40101）；不符合策略显示字段级 40001 文案；40302 不会出现在本页（本页是首登唯一放行接口）。
- 键盘：Tab 顺序为当前密码 → 新密码 → 确认密码 → 保存；回车提交。

---

## 10. 动效规范

### 10.1 过渡动画

| Token | 时长 | 缓动 | 用途 |
|---|---|---|---|
| `--bx-duration-fast` | 120ms | `ease-out` | 行悬停、图标反馈 |
| `--bx-duration-base` | 150ms | `ease-out` | 按钮、输入框状态 |
| `--bx-duration-medium` | 200ms | `cubic-bezier(.2,0,0,1)` | 弹窗、抽屉、主题切换 |
| `--bx-duration-slow` | 250ms | `cubic-bezier(.2,0,0,1)` | 页面级过渡 |
| `--bx-duration-toast` | 300ms | `ease-out` | Toast 进出 |

### 10.2 Keyframes 动画

| 动画名 | 用途 |
|---|---|
| `bx-fade-in` | 浮层、Toast 淡入 |
| `bx-slide-up` | 对话框、底部操作栏 |
| `bx-spin` | 加载图标 |
| `bx-shimmer` | 骨架屏 |
| `bx-pulse` | AI 流式输出光标 |

统一规则：

- 尊重 `prefers-reduced-motion: reduce`：关闭位移、缩放与循环动画，仅保留即时状态变化。
- 动效不改变布局尺寸，不阻塞交互。
- 管理端以 120–200ms 为主，不使用滚动视差、连续漂浮等干扰性动画。

---

## 附录 A：Light / Dark 模式快速对照

| 场景 | Light | Dark |
|---|---|---|
| 页面背景 | `#F8FAFC` | `#0B1220` |
| 卡片/面板 | `#FFFFFF` | `#111827` |
| 主文字 | `#1E293B` | `#F8FAFC` |
| 次文字 | `#475569` | `#CBD5E1` |
| 边框 | `#E2E8F0` | `#334155` |
| 主色 | `#2563EB` | `#2563EB` |
| 链接 | `#2563EB` | `#60A5FA` |
| 成功 | `#16A34A` | `#22C55E` |
| 警告 | `#D97706` | `#F59E0B` |
| 危险 | `#DC2626` | `#EF4444` |
| 信息 | `#0369A1` | `#38BDF8` |

主题切换方式：

```html
<html data-theme="light" class="">
<!-- 切换后 -->
<html data-theme="dark" class="dark">
```

```js
// 首屏防闪烁：在 <head> 中同步执行
const saved = localStorage.getItem('bx-theme');
if (saved === 'dark') {
  document.documentElement.dataset.theme = 'dark';
  document.documentElement.classList.add('dark');
}
```

Element Plus 深色覆盖：

```css
html.dark {
  --el-bg-color: var(--bx-color-surface);
  --el-bg-color-page: var(--bx-color-bg);
  --el-text-color-primary: var(--bx-text-primary);
  --el-text-color-regular: var(--bx-text-secondary);
  --el-border-color: var(--bx-border-default);
  --el-color-primary: var(--bx-color-primary);
}
```

## 附录 B：基础 Token 通用公式

```css
:root {
  /* 间距：4px 基准 */
  --bx-space-1: 4px;
  --bx-space-2: calc(var(--bx-space-1) * 2);
  --bx-space-3: calc(var(--bx-space-1) * 3);
  --bx-space-4: calc(var(--bx-space-1) * 4);
  --bx-space-6: calc(var(--bx-space-1) * 6);
  --bx-space-8: calc(var(--bx-space-1) * 8);

  /* 圆角：4px 基准 */
  --bx-radius-sm: 6px;
  --bx-radius-md: 8px;
  --bx-radius-lg: 12px;
  --bx-radius-pill: 999px;

  /* 字号：12px 起，按语义递增 */
  --bx-text-12: 12px;
  --bx-text-13: 13px;
  --bx-text-14: 14px;
  --bx-text-16: 16px;
  --bx-text-18: 18px;
  --bx-text-20: 20px;
  --bx-text-24: 24px;
  --bx-text-28: 28px;
  --bx-text-32: 32px;

  /* 动效 */
  --bx-duration-fast: 120ms;
  --bx-duration-base: 150ms;
  --bx-duration-medium: 200ms;
  --bx-duration-slow: 250ms;
}
```

派生规则：

- 间距只使用 4px 的整数倍；禁止 5px、7px、10px 等孤立值。
- 圆角只使用 0/6/8/12/16/999；嵌套组件内圆角 = 外圆角 − 内边距，最小 4px。
- 阴影只使用 sm/md/lg/focus 四档；深色模式不新增彩色阴影。
- 字号只使用上表阶梯；新增字号必须先扩展 Token，再使用。