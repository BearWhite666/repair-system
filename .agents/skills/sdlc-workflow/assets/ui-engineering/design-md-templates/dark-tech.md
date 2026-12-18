# <项目名> Design System — 暗黑科技风（Dark Tech / Cyber）

> **风格 DNA**: 深色底 + 霓虹强调色 + 微发光 + 等宽字体点缀 + 网格/扫描线装饰。数据密集型产品的仪表盘美学
> **Token 组织**: 默认 CSS Custom Properties（`--ns-*`），以 Dark 为默认主题（Light 为可选反转）
> **填充方式**: `<>` 占位按项目实际填写；章节编号与 design-system-prompt.md 目录模板一致

## 1. Design Token 总览

命名空间 `--ns-*`；三层（基础 → 语义 → 主题）；Dark 为默认，Light 仅反转中性层、霓虹色保持。

## 2. 色彩体系

| Token | Dark（默认） | Light（可选） | 用途 |
|---|---|---|---|
| `--ns-bg-page` | `#0A0E14` | `#F8FAFC` | 页面背景 |
| `--ns-bg-panel` | `#111827` | `#FFFFFF` | 面板/卡片 |
| `--ns-bg-elevated` | `#161B22` | `#FFFFFF` | 浮层 |
| `--ns-text-primary` | `#E5E7EB` | `#111827` | 主要文字 |
| `--ns-text-secondary` | `#6B7280` | `#6B7280` | 次要文字 |
| `--ns-neon-primary` | `#00FF9C` | `#059669` | 霓虹主色（数据/强调） |
| `--ns-neon-blue` | `#3B82F6` | `#2563EB` | 信息/链接 |
| `--ns-neon-magenta` | `#F472B6` | `#DB2777` | 警告级强调 |
| `--ns-line` | `#1F2937` | `#E5E7EB` | 边框/网格线 |
| `--ns-danger` / `-warning` / `-success` | `#FF4D5E` / `#FFB020` / `#00FF9C` | 深化版 | 语义色 |

## 3. 字体系统

| Token | 值 | 用途 |
|---|---|---|
| `--ns-font-sans` | `'Inter', 'PingFang SC', sans-serif` | 界面文字 |
| `--ns-font-mono` | `'JetBrains Mono', 'SF Mono', monospace` | **数据/指标/代码/时间戳**（该风格签名） |
| `--ns-text-display` | `40px / 700` | 大标题 |
| `--ns-text-data` | `28px / 500 mono` | 关键指标数值 |
| `--ns-text-label` | `11px / 500 / 全大写 / 0.08em 字距` | 面板标签 |

## 4. 间距系统

紧凑仪表盘节奏：4/8/12/16/20/24/32/40px；面板间距 16–24px。

## 5. 圆角系统

| Token | 值 | 用途 |
|---|---|---|
| `--ns-radius-sm` | `6px` | 标签/徽标 |
| `--ns-radius-md` | `8px` | 输入框/按钮 |
| `--ns-radius-lg` | `12px` | 面板 |

## 6. 阴影系统（微发光为主）

| Token | 值 | 用途 |
|---|---|---|
| `--ns-shadow-panel` | `0 1px 3px rgba(0,0,0,0.4)` | 面板常规 |
| `--ns-glow-primary` | `0 0 12px rgba(0,255,156,0.25)` | 霓虹元素辉光 |
| `--ns-glow-strong` | `0 0 24px rgba(0,255,156,0.45)` | 激活/关键指标 |

## 7. 层级与遮罩

z-index 分层（内容/悬浮/下拉/弹窗/Toast）；遮罩 `rgba(0,0,0,0.60)`；背景装饰层（网格线/扫描线）z-index 置于内容之下。

## 8. 组件规范

三件套逐组件输出。风格签名规则：

| 组件 | 签名规则 |
|---|---|
| 面板/卡片 | `--ns-bg-panel` + `1px --ns-line` 边框 + 面板阴影；标题用全大写小标签 |
| 按钮 | 主按钮霓虹实底深色字 + `--ns-glow-primary`；次按钮透明底霓虹描边；Hover 辉光增强 |
| 指标卡 | 数值用 `--ns-font-mono` + 数据色；涨跌用语义色 |
| 输入框 | 深底 `1px` 边框；Focus 边框转霓虹 + 辉光 |
| 表格 | 行分隔 `--ns-line`；悬浮行 `rgba(0,255,156,0.04)` |

## 9. 布局规范

侧边栏 + 多面板仪表盘布局；背景可加静态网格线（`--ns-line` 1px，透明度 ≤ 30%）；断点：移动堆叠 / ≥768px 双列 / ≥1024px 完整面板栅格。

## 10. 动效规范

`200ms ease-out`；数据刷新用微闪烁或数字滚动（≤ 500ms）；禁长距离位移动画；加载用骨架屏 `shimmer`（低亮度）。
