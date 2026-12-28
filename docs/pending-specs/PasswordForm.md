# PasswordForm · 候选规范

首次改密与个人中心账号安全共用原真实改密校验。真实使用：repair-web/src/views/auth/ChangePasswordView.vue、repair-web/src/views/profile/PersonalCenterView.vue。

## 尺寸规格

| 项目 | 当前实现 |
|---|---|
| 密码输入 | 3 个 Element Plus large 全宽控件 |
| 提交按钮 | 首次改密 w-full；个人中心移动端 min-h-touch，桌面使用原按钮规格 |

## 状态颜色

| 项目 | 当前实现 |
|---|---|
| 字段错误 | 沿用 Element Plus el-form-item__error |
| 非字段错误 | border-line-danger、bg-danger-bg、text-danger-fg 的系统错误提示 |

## 交互反馈

| 项目 | 当前实现 |
|---|---|
| 会话 | 同一个改密 API，成功按原规则轮换令牌并清空三项 |
| 错误归位 | 旧密码错误提示当前密码字段且保留会话，真实无效令牌按原登录流程处理 |
