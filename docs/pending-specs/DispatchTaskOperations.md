# DispatchTaskOperations 候选规范

页面专属候选，任务调度审批与直接改派复用现有队列办理壳，不新增全站视觉风格。

## 尺寸规格

| 部位 | 当前实现 | 约束 |
| --- | --- | --- |
| 双栏 | lg 及以上 minmax(0,1.12fr) / minmax(0,1fr)，gap-4 | 1024px 以下由列表和详情切换，不横向溢出 |
| 详情卡 | rounded-table、border-line、p-4；资格双卡 sm:grid-cols-2、p-3 | 沿用调度原 Token，不另设固定宽度 |
| 确认层 | Element Plus 居中、append-to-body，min(92vw, 32rem)；原因三行、500字符 | 四档宽度与窄屏真实复拍已覆盖 |

## 状态颜色

| 部位 | 颜色 Token | 适用范围 |
| --- | --- | --- |
| 审批与改派确认 | Element Plus primary（项目主色） | 只能当前真实办理资格，提交时 loading |
| 待审提醒 | bg-primary-subtle、text-body-sm | 改派将失效旧申请时提示 |
| 已失资格/写入错误 | text-danger-fg | 明确错误，不以颜色替代原因 |
| 普通原因及上下文 | bg-surface-sunken、text-ink-secondary/text-ink-caption | 可读说明与已办理状态 |

## 交互反馈

| 元素 | 当前行为 | 边界 |
| --- | --- | --- |
| 审批/改派 | 打开时冻结工单、请求、版本、目标和动作 | 切换路由/目标立即清旧意图，409只重读原目标，不跨工单 |
| 驳回/改派 | 500字以内必填原因，未填禁止确认 | 提交中禁止重复、禁取消/遮罩/ESC关闭 |
| 空态/资格失效 | AdminEmptyState 或明确资格文字、禁通过 | 无合格目标不能提交；失效/缺能力无伪入口 |
| 焦点与返回 | 沿用 Element Plus 焦点；详情回原目录筛选/分页和按钮 | 无任意URL与错误目标回退 |

B3 实际目录、审批和四分段复拍及原交互用例见 task UI 验收。
