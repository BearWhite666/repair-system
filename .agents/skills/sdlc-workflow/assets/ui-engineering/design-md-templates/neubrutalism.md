# <项目名> Design System — 新粗野主义（Neubrutalism / 野兽风）

> **风格 DNA**: 高饱和撞色 + 粗黑描边 + 硬阴影（无模糊）+ 小圆角/直角 + 超粗字体。反精致、反柔和，视觉冲击力优先
> **Token 组织**: 默认 CSS Custom Properties（`--ns-*`）；Tailwind v4 用 `@theme`，v3 经 `<alpha-value>` 桥接
> **填充方式**: `<>` 占位按项目实际填写；章节编号与 design-system-prompt.md 目录模板一致

## 1. Design Token 总览

命名空间 `--ns-*`；基础 → 语义 → 主题（Light/Dark 均保持撞色基因，Dark 底色换深灰但边框纯白）。

## 2. 色彩体系

| Token | Light | Dark | 用途 |
|---|---|---|---|
| `--ns-bg-page` | `#FFFDF5` | `#1A1A1A` | 页面背景（米白/深灰） |
| `--ns-bg-card` | `#FFFFFF` | `#262626` | 卡片背景 |
| `--ns-primary` | `#FF5C00` | `#FF5C00` | 主色（高饱和橙） |
| `--ns-accent-blue` | `#0044FF` | `#0044FF` | 撞色蓝 |
| `--ns-accent-yellow` | `#FFD02F` | `#FFD02F` | 撞色黄（高亮块） |
| `--ns-accent-green` | `#00A878` | `#00A878` | 撞色绿（成功） |
| `--ns-text-primary` | `#111111` | `#FFFFFF` | 主要文字（纯黑/纯白） |
| `--ns-text-secondary` | `#444444` | `#CCCCCC` | 次要文字 |
| `--ns-border-strong` | `#111111` | `#FFFFFF` | 粗描边 |
| `--ns-danger` / `-warning` / `-success` | `#E5484D` / `#F5A623` / `#00A878` | 同 Light | 语义色（保持高饱和） |

禁止使用半透明灰阶过渡色；撞色之间直接并置，不加中间调和色。

## 3. 字体系统

| Token | 值 | 用途 |
|---|---|---|
| `--ns-font-display` | `'Archivo Black', 'Inter', sans-serif`（800–900 字重） | 大标题（超大号，可全大写） |
| `--ns-font-sans` | `'Inter', 'Noto Sans SC', sans-serif` | 正文 |
| `--ns-text-display` | `clamp(36px, 6vw, 72px)` | Hero 标题 |
| `--ns-text-title` | `24px / 700` | 章节标题 |
| `--ns-text-body` | `16px / 400` | 正文 |
| `--ns-text-tag` | `12px / 700 / 全大写` | 标签（配色块使用） |

## 4. 间距系统

间距节奏偏紧凑，衬托内容块的"堆叠感"：4/8/12/16/24/32/48px；区块间距 48px 起以保持撞色块的呼吸。

## 5. 圆角系统

| Token | 值 | 用途 |
|---|---|---|
| `--ns-radius-sharp` | `0px` | 主按钮/标签（直角优先） |
| `--ns-radius-sm` | `4px` | 输入框 |
| `--ns-radius-md` | `8px` | 卡片（上限，禁大圆角） |

## 6. 阴影系统（本风格核心：硬阴影，无模糊）

| Token | 值 | 用途 |
|---|---|---|
| `--ns-shadow-hard-sm` | `3px 3px 0 var(--ns-border-strong)` | 小元素 |
| `--ns-shadow-hard` | `6px 6px 0 var(--ns-border-strong)` | 按钮/卡片（默认） |
| `--ns-shadow-hard-lg` | `10px 10px 0 var(--ns-border-strong)` | 弹出层/强调块 |

禁用 `blur > 0` 的柔和阴影。

## 7. 层级与遮罩

z-index 最小分层（内容/悬浮/遮罩/弹窗）；遮罩 `rgba(17,17,17,0.6)`；禁 backdrop-blur（毛玻璃与该风格互斥）。

## 8. 组件规范

三件套（尺寸/状态/交互反馈）逐组件输出。风格签名规则：

| 组件 | 签名规则 |
|---|---|
| 按钮 | 实色撞色底 + `3px solid` 黑边 + 硬阴影；Hover 位移 `translate(2px,2px)` 且阴影缩短至 `4px 4px`（按压感）；Disabled 灰底黑边 |
| 卡片 | 白底黑边硬阴影；Hover 平移 -2px 阴影加深 |
| 标签 | 撞色色块 + 黑边 + 全大写粗体 |
| 输入框 | 白底黑边；Focus 边框加粗至 `4px`（而非变色 ring） |

## 9. 布局规范

允许打破常规栅格：色块错位堆叠、贴边裁切；但仍需断点表（移动单列 / ≥768px 双列 / ≥1024px 完整栅格）与内容最大宽度约束。

## 10. 动效规范

快而硬：`100–150ms`、`steps` 或线性缓动优先；只允许位移/缩放/阴影切换，禁淡入漂浮类柔和动效。
