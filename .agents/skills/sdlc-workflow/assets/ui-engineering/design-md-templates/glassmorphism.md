# <项目名> Design System — 玻璃拟态（Glassmorphism）

> **风格 DNA**: 半透明毛玻璃卡片（backdrop-blur + rgba 底）+ 彩色渐变背景 + 大圆角 + 柔光阴影。**渐变与模糊是该风格的构成要件，属于"明确要求"的例外**（baseline 规则 2 的渐变禁令在此风格下不适用，但仅限背景与卡片底，按钮文字仍禁）
> **Token 组织**: 默认 CSS Custom Properties（`--ns-*`）
> **填充方式**: `<>` 占位按项目实际填写；章节编号与 design-system-prompt.md 目录模板一致

## 1. Design Token 总览

命名空间 `--ns-*`；三层（基础 → 语义 → Light/Dark）；玻璃参数（透明度/模糊/描边）独立成组便于全局调节。

## 2. 色彩体系

| Token | Light | Dark | 用途 |
|---|---|---|---|
| `--ns-bg-gradient` | `linear-gradient(135deg, #7F00FF, #E100FF)` | `linear-gradient(135deg, #1E1145, #3B1370)` | 页面渐变底（该风格核心） |
| `--ns-glass-bg` | `rgba(255,255,255,0.15)` | `rgba(255,255,255,0.08)` | 玻璃卡底 |
| `--ns-glass-bg-strong` | `rgba(255,255,255,0.28)` | `rgba(255,255,255,0.14)` | 玻璃卡底（强，弹层用） |
| `--ns-glass-border` | `rgba(255,255,255,0.30)` | `rgba(255,255,255,0.18)` | 玻璃描边（1px） |
| `--ns-text-primary` | `#FFFFFF` | `#FFFFFF` | 主要文字（恒白） |
| `--ns-text-secondary` | `rgba(255,255,255,0.72)` | `rgba(255,255,255,0.64)` | 次要文字 |
| `--ns-accent` | `#FFFFFF` | `#FFFFFF` | 强调/主按钮（玻璃上用白实底） |
| `--ns-danger` / `-success` | `#FF5C7A` / `#4ADE80` | 同 | 语义色 |

## 3. 字体系统

| Token | 值 | 用途 |
|---|---|---|
| `--ns-font-sans` | `'Inter', 'PingFang SC', sans-serif` | 全局 |
| `--ns-text-display` | `48px / 700` | Hero 标题（白色高对比） |
| `--ns-text-body` | `15px / 400` | 正文 |
| 字重阶梯 | 400 / 500 / 700 | — |

## 4. 间距系统

4/8/12/16/24/32/48px；玻璃卡片间距 24px（卡间需透出背景渐变）。

## 5. 圆角系统

| Token | 值 | 用途 |
|---|---|---|
| `--ns-radius-lg` | `24px` | 玻璃卡片 |
| `--ns-radius-xl` | `32px` | 弹窗/大面板 |
| `--ns-radius-full` | `9999px` | 按钮/头像 |

## 6. 阴影系统（柔光，与 blur 配合）

| Token | 值 | 用途 |
|---|---|---|
| `--ns-shadow-glass` | `0 8px 32px rgba(0,0,0,0.15)` | 玻璃卡片 |
| `--ns-shadow-glass-lg` | `0 16px 48px rgba(0,0,0,0.25)` | 弹窗 |
| `--ns-glow` | `0 0 24px rgba(255,255,255,0.25)` | 高亮元素辉光 |

## 7. 层级与遮罩（本风格核心：backdrop-blur）

| Token | 值 | 用途 |
|---|---|---|
| `--ns-blur-card` | `20px` | 玻璃卡片 |
| `--ns-blur-modal` | `32px` | 弹窗 |
| `--ns-blur-nav` | `12px` | 顶栏 |

遮罩 `rgba(0,0,0,0.30)`；玻璃元素叠放层级 ≤ 3 层，禁止玻璃叠玻璃（可读性崩坏）。

## 8. 组件规范

三件套逐组件输出。风格签名规则：

| 组件 | 签名规则 |
|---|---|
| 卡片 | 玻璃三件套：`--ns-glass-bg` + `backdrop-blur: --ns-blur-card` + `1px --ns-glass-border` |
| 按钮 | 主按钮白色实底（保证对比度），次按钮玻璃底白描边；禁渐变按钮 |
| 导航栏 | 吸顶玻璃 `--ns-blur-nav`，滚动后透明度增强 |
| 输入框 | 玻璃底 + 白描边；Focus 描边转纯白 + 辉光 |

对比度红线：玻璃上的正文文字对拍背景后对比度 ≥ 4.5:1，不达标须加深玻璃底。

## 9. 布局规范

渐变背景上以浮岛式卡片布局为主；断点：移动单列 / ≥768px 双列 / ≥1024px 浮岛栅格；背景渐变可加静态光斑（blob）装饰层。

## 10. 动效规范

`250–300ms ease-in-out`；卡片 Hover 上浮 4px + 阴影增强；背景光斑缓慢漂移（≥20s 循环）；禁生硬跳变。
