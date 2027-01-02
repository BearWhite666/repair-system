# AppSkeleton 组件候选规范

适用：初始或局部内容读取且无可用内容，保持真实内容版型；复用 Element Plus Skeleton，1.4 s 循环扫光，明暗主题表面 Token，减少动态时静止。

接口：variant = table/list/detail/dashboard/text/inline/image；rows、columns 调整占位几何；framed 适用于无外层表格容器；label 提供非可视读屏状态。占位本身不可点击、不可作为真实数字或数据。

触发与退出：只在实际读取条件成立时渲染；成功、真空、异常、权限拒绝立即卸载；已有数据或输入不清空仅因局部刷新。提交、上传、AI 生成等动作保留专用进度或按钮状态。

实际复用：见 docs/ui-assets.md；用户尚未完成本轮视觉验收。
