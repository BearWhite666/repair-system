# NotificationCenter · 三端统一通知入口候选规范

已由共享管理/维修 AdminHeader 与独立报修 UserLayout 实际渲染，维修任务和险情值班不再直接各挂铃铛。保留原管理端 ElDialog、AdminDialogHeading 和 NoticeList；身份、连接、增量、未读在同一 Pinia store。

## 尺寸规格

| 部位 | 现行依据 | 响应式 |
| --- | --- | --- |
| 铃铛 | design.md §8.1；h-touch/w-touch，桌面 h-tool/w-tool，22px Iconify 铃铛 | 读屏名称含真实未读数，视觉超 99 显示 99+ |
| 模态 | design.md §8.8；既有 reference-dialog，宽度与边距使用原 Token | 最大区块高度 100dvh 减 space-8，总体可垂直滚动 |
| 状态行 | design.md §8.5；space-2 间隙，未读胶囊，32px 最小已读操作 | 空间不足时允许换行，始终可见关闭与已读 |
| 列表与页 | NoticeList 实装规范；滚动区 min(25rem, 52dvh) | 加载更多独立在列表底部；移动端无横向溢出 |

## 状态颜色

| 状态 | Token | 非颜色提示 |
| --- | --- | --- |
| 新通知 | color-danger-fg 徽标、color-on-primary 字，列表计数 primary-subtle/link | 数字及铃铛读屏标签 |
| 标读操作 | color-link，hover primary-subtle | 键盘焦点 border-focus 内描边；不加下划线 |
| 禁用 / 失败 / 空载 | text-disabled；错误沿用 NoticeList；真实空载使用 AdminEmptyState | 禁用、重试、空载各自明确，不将失败伪装为零 |

## 交互反馈

| 操作 | 实际行为 |
| --- | --- |
| 打开 / 关闭 | 点击铃铛打开；打开不标读；Escape 关闭并归还焦点 |
| 单条 / 全部已读 | 标读不关闭、不执行接管或验收；批量只使用最新已展示快照，不清并发新到项 |
| 跳转 / 权限 | 从结构化目标与当前角色解析本地路由；目标无权限时明确提示、不选第一条；不提供聊天占位跳转 |
| 连线 / 恢复 | 单登录会话一条连接；断开前台使用 HTTP 补偿，切换账号清除旧列表与票据 |
| 旧 V10 | 接口明确未支持时才读取旧本人通知；不显示旧端未实现的全读，不误计导入数据 |

## V12 已读清除增量（需后端明确支持）

- 服务端 feed 明确返回 dismissalEnabled=true 与有效全量 readCount 时才展示单条删除和顶部“清除全部已读”；V11（无能力位）及 V10 不展示。管理端导入数据不纳入计数或删除。
- 两个顶部操作保留 32px 最小操作高度、space-1 间距，可完整换行；清除操作使用 danger-fg / danger-bg，仍无下划线并保留 2px border-focus 轮廓。320px 下确认标题使用四字、正文显示冻结快照条数。
- 批量确认复用 reference-dialog、AdminDialogHeading、ElButton 与 Iconify 垃圾桶图标，取消及确认相互独立；确认期间禁用重复请求，关闭后归还合理焦点。仅在存在当前全量可见已读通知且已同步签名快照时允许发起。
- 打开确认时冻结账号与快照令牌，确认期间新到、新读或更高 generation 的合法补报不删除。单条以当前显示的 id/createdSeq 为边界；服务器实际成功后才移除，失败保留原行并提示重试。
- 两会话以 HIDDEN 变化和 HTTP 补偿同步；更新更高代次可再次出现，旧分页不可复活同代隐藏行。未读及工单、险情、Outbox 不受清除操作影响。


## V12 查看成功后标读增量

铃铛开启仍不自动标读。查看工单/任务/待派单/险情时，在后端明确 readGenerationEnabled=true 且目标页面取得对应已授权内容后，自动标记点击的本人未读通知指定 createdSeq；旧协议继续手动标读。目标失权、导航退出、导入、已读重复点击不发标读；失败保留未读并明确提示，代次冲突刷新而不重复标记新补报。样式、焦点、独立导航、工单确认、险情接管和聊天读态不变。


## 管理/维修共享控制台

共同 AdminHeader 按当前工作区显式传 role，管理员保留原导入入口，维修工作区（含兼任）不请求/展示管理导入。原 V12 代次标读、隐藏、未读与授权深链规则不变，值班页面不重复渲染该组件。

## P2 增量

P2 CHAT_MESSAGE 目标只按 WORKER_CHAT/USER_CHAT 映射结构化受控 chat=1；先授权详情再实际聊天GET渲染成功后标记点击的原铃铛代际，其他已读/清除不推进chat游标。旧V12不提供虚假入口。
