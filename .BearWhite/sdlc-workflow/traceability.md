# sdlc-workflow 追踪链

> 2027-01-01：REQ-log-01 原外部链路 AC-log-04 以及集中 Loki/Jaeger 专属断言退休；保留需求和测试历史编号以追溯，退休不等于通过。现行范围见需求规格 §3.18 和测试计划范围说明。

## ID 规则

- `INS-<nn>`：调研洞察
- `CMP-<nn>`：竞品
- `OSS-<nn>`：开源项目
- `ARC-<nn>`：架构决策
- `ALG-<nn>`：既有算法候选，保留稳定引用
- `REQ-<feature>-<nn>`：功能需求
- `AC-<feature>-<nn>`：验收标准
- `NFR-<feature>-<nn>`：非功能需求
- `FLW-<feature>-<view>-<nn>`：统一业务流程图节点（原 business / boundary / exception ID 保留）
- `PKG-<feature>-<nn>`：包
- `CLS-<feature>-<nn>`：类
- `API-<feature>-<nn>`：接口
- `MOD-<feature>-<nn>`：模块间接口
- `TBL-<feature>-<nn>`：数据表
- `TC-<feature>-<level>-<nn>`：测试用例（U/P/I/S/A；E2E 属 S）

## 覆盖矩阵

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| INS-01 | CMP-01, CMP-02, CMP-05 | 现状入口分散 vs 竞品多渠道覆盖 | 调研报告 §2.2 |
| INS-02 | ALG-01, ALG-02, ALG-03 | 描述结构化候选 | 技术调研 §4.1 |
| INS-03 | CMP-02, CMP-05 | 进度可见与超时升级对照 | 调研报告 §2.2 |
| INS-04 | CMP-02, CMP-05 | 派单与改派能力对照 | 调研报告 §2.2 |
| INS-05 | CMP-02, CMP-05 | 超时提醒能力对照 | 调研报告 §2.2 |
| INS-06 | CMP-05 | 超时闭环空缺 | 调研报告 §2.3 |
| INS-07 | CMP-01, CMP-02, CMP-03 | 统计能力对照 | 调研报告 §2.2 |
| INS-08 | CMP-03, CMP-04, CMP-06 | 校园专用与通用平台差异 | 调研报告 §2.3 |
| INS-09 | CMP-05 | 权限隔离能力对照 | 调研报告 §2.2 |
| INS-10 | ALG-01, ALG-03 | 主路径与规则降级 | 技术调研 §4.3 |
| INS-11 | CMP-01, CMP-02, CMP-04, CMP-05 | 工单内沟通与外部 IM 承接对照 | 调研报告 §2.2 |
| INS-01 | REQ-faq-01, REQ-assistant-01 | 现状入口分散 → FAQ 自助与 AI 诊断入口 | 需求规格 §3.2、§3.3 |
| INS-02 | REQ-report-01, REQ-faq-01, REQ-chat-01, REQ-category-01 | 描述与沟通问题 | 需求规格 §3.1、§3.2、§3.4、§3.15 |
| INS-03 | REQ-progress-01, REQ-acceptance-01, REQ-notification-01 | 进度与验收 | 需求规格 §3.5、§3.7、§3.17 |
| INS-04 | REQ-dispatch-01, REQ-task-01 | 派单与在岗 | 需求规格 §3.9、§3.12 |
| INS-05 | REQ-sla-01, REQ-progress-01, REQ-notification-01 | 超时与通知 | 需求规格 §3.6、§3.5、§3.17 |
| INS-06 | REQ-sla-01, REQ-dispatch-01, REQ-task-01 | 超时闭环 | 需求规格 §3.6、§3.9、§3.12 |
| INS-07 | REQ-dashboard-01, REQ-assessment-01, REQ-acceptance-01 | 统计与考核 | 需求规格 §3.8、§3.11、§3.7 |
| INS-08 | REQ-dispatch-01, REQ-progress-01 | 派单匹配与跟踪 | 需求规格 §3.9、§3.5 |
| INS-09 | REQ-auth-01, REQ-users-01 | 权限边界 | 需求规格 §3.13、§3.14 |
| INS-10 | REQ-report-01, REQ-faq-01, REQ-assistant-01 | AI 降级 | 需求规格 §3.1、§3.2、§3.3 |
| INS-11 | REQ-chat-01 | 工单内沟通 | 需求规格 §3.4 |
| 用户新增（2026-12-02） | REQ-log-01, REQ-kb-01 | 日志与知识库支撑 | 需求规格 §3.18、§3.19 |
| CMP-01 | REQ-dashboard-01, REQ-dispatch-01 | 统计与派单模式对照 | 需求规格 §2 |
| CMP-02 | REQ-report-01, REQ-inventory-01 | 智能识别与配件库存对照 | 需求规格 §2 |
| CMP-03 | REQ-assessment-01, REQ-inventory-01 | 绩效与耗材对照 | 需求规格 §2 |
| CMP-04 | REQ-task-01, REQ-inventory-01 | 现场签到与备件对照 | 需求规格 §2 |
| CMP-05 | REQ-sla-01, REQ-auth-01 | 超时升级与权限隔离对照 | 需求规格 §2 |
| CMP-06 | REQ-inventory-01, REQ-acceptance-01 | 耗材与投诉对照 | 需求规格 §2 |

### REQ → AC

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| REQ-report-01 | AC-report-01, AC-report-02, AC-report-03, AC-report-04 | 需求验收 | 需求规格 §3.1 |
| REQ-faq-01 | AC-faq-01, AC-faq-02, AC-faq-03, AC-faq-04, AC-faq-05, AC-faq-07 | 需求验收 | 需求规格 §3.2 |
| REQ-assistant-01 | AC-assistant-01, AC-assistant-02, AC-assistant-03, AC-assistant-04, AC-assistant-05, AC-assistant-06, AC-assistant-07, AC-assistant-08, AC-assistant-09 | 需求验收 | 需求规格 §3.3 |
| REQ-chat-01 | AC-chat-01, AC-chat-02, AC-chat-03 | 需求验收 | 需求规格 §3.4 |
| REQ-progress-01 | AC-progress-01, AC-progress-02, AC-progress-03 | 需求验收 | 需求规格 §3.5 |
| REQ-sla-01 | AC-sla-01, AC-sla-02, AC-sla-03 | 需求验收 | 需求规格 §3.6 |
| REQ-acceptance-01 | AC-acceptance-01, AC-acceptance-02, AC-acceptance-03, AC-acceptance-04, AC-acceptance-05 | 需求验收 | 需求规格 §3.7 |
| REQ-dashboard-01 | AC-dashboard-01, AC-dashboard-02, AC-dashboard-03 | 需求验收 | 需求规格 §3.8 |
| REQ-dispatch-01 | AC-dispatch-01, AC-dispatch-02, AC-dispatch-03, AC-dispatch-04 | 需求验收 | 需求规格 §3.9 |
| REQ-inventory-01 | AC-inventory-01, AC-inventory-02, AC-inventory-03, AC-inventory-04 | 需求验收 | 需求规格 §3.10 |
| REQ-assessment-01 | AC-assessment-01, AC-assessment-02, AC-assessment-03 | 需求验收 | 需求规格 §3.11 |
| REQ-task-01 | AC-task-01, AC-task-02, AC-task-03, AC-task-04, AC-task-05, AC-task-06, AC-task-07, AC-task-08, AC-task-09, AC-task-10 | 需求验收 | 需求规格 §3.12 |
| REQ-auth-01 | AC-auth-01, AC-auth-02, AC-auth-03, AC-auth-04, AC-auth-05, AC-auth-06 | 需求验收 | 需求规格 §3.13 |
| REQ-users-01 | AC-users-01, AC-users-02, AC-users-03, AC-users-04, AC-users-05, AC-users-06 | 需求验收 | 需求规格 §3.14 |
| REQ-category-01 | AC-category-01, AC-category-02, AC-category-03 | 需求验收 | 需求规格 §3.15 |
| REQ-file-01 | AC-file-01, AC-file-02, AC-file-03 | 需求验收 | 需求规格 §3.16 |
| REQ-notification-01 | AC-notification-01, AC-notification-02, AC-notification-03, AC-notification-04 | 需求验收 | 需求规格 §3.17 |
| REQ-log-01 | AC-log-01, AC-log-02, AC-log-03, AC-log-04, AC-log-05, AC-log-06, AC-log-07, AC-log-08, AC-log-09 | 需求验收 | 需求规格 §3.18 |
| REQ-kb-01 | AC-kb-01, AC-kb-02, AC-kb-03, AC-kb-04, AC-kb-05, AC-kb-06, AC-kb-07, AC-kb-08, AC-kb-09, AC-kb-10 | 需求验收 | 需求规格 §3.19 |

### NFR → 测量方法

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| NFR-global-01 | 需求规格 §4 测量方法 | 性能验证 | 需求规格 §4 |
| NFR-global-02 | 需求规格 §4 测量方法 | AI 降级验证 | 需求规格 §4 |
| NFR-global-03 | 需求规格 §4 测量方法 | 并发验证 | 需求规格 §4 |
| NFR-global-04 | 需求规格 §4 测量方法 | 安全验证 | 需求规格 §4 |
| NFR-global-05 | 需求规格 §4 测量方法 | 兼容性验证 | 需求规格 §4 |
| NFR-global-06 | 需求规格 §4 测量方法 | 部署验证 | 需求规格 §4 |
| NFR-global-07 | 需求规格 §4 测量方法 | 数据一致性验证 | 需求规格 §4 |
| NFR-global-08 | 需求规格 §4 测量方法 | AI 助手性能验证 | 需求规格 §4 |
| NFR-global-09 | 需求规格 §4 测量方法 | AI 助手安全验证 | 需求规格 §4 |
| NFR-global-10 | 需求规格 §4 测量方法 | AI 助手可评测性验证 | 需求规格 §4 |
| NFR-global-11 | 需求规格 §4 测量方法 | AI 助手隐私验证 | 需求规格 §4 |
| NFR-global-12 | 需求规格 §4 测量方法 | 日志性能与可用性验证 | 需求规格 §4 |
| NFR-global-13 | 需求规格 §4 测量方法 | 审计完整性验证 | 需求规格 §4 |
| NFR-global-14 | 需求规格 §4 测量方法 | 日志隐私验证 | 需求规格 §4 |
| NFR-global-15 | 需求规格 §4 测量方法 | 诊断检索验证 | 需求规格 §4 |
| NFR-global-16 | 需求规格 §4 测量方法 | 保留与容量验证 | 需求规格 §4 |
| NFR-global-17 | 需求规格 §4 测量方法 | 降级提示覆盖率验证 | 需求规格 §4 |
| NFR-global-18 | 需求规格 §4 测量方法 | 知识库发布与降级验证 | 需求规格 §4 |

### AC → TC（模块 1）

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| AC-auth-01 | TC-auth-I-01、TC-auth-I-06、TC-auth-U-05、TC-global-A-01 | 接口/单元/验收验证 | 测试计划 §5.1、§5.3、§5.6 |
| AC-auth-02 | TC-auth-I-02、TC-auth-I-06、TC-auth-U-02、TC-auth-U-05 | 接口/单元验证 | 测试计划 §5.1、§5.3 |
| AC-auth-03 | TC-auth-U-04、TC-auth-P-01、TC-auth-I-03、TC-global-S-04 | 单元/包间/接口/系统验证 | 测试计划 §5.1–§5.5 |
| AC-auth-04 | TC-auth-U-04、TC-auth-P-01、TC-auth-E-01、TC-global-A-02 | 单元/包间/端到端/验收验证 | 测试计划 §5.1–§5.6 |
| AC-auth-05 | TC-auth-U-03、TC-auth-I-04、TC-auth-I-06、TC-auth-E-02、TC-global-A-01 | 单元/接口/端到端/验收验证 | 测试计划 §5.1、§5.3、§5.4、§5.6 |
| AC-auth-06 | TC-auth-U-01、TC-auth-U-03、TC-auth-I-05 | 单元/接口验证 | 测试计划 §5.1、§5.3 |
| AC-users-01 | TC-users-U-02、TC-users-I-01、TC-users-I-07、TC-users-E-01 | 单元/接口/端到端验证 | 测试计划 §5.1、§5.3、§5.4 |
| AC-users-02 | TC-users-I-02、TC-users-P-01 | 接口/包间验证 | 测试计划 §5.2、§5.3 |
| AC-users-03 | TC-users-I-03、TC-global-A-02 | 接口/验收验证 | 测试计划 §5.3、§5.6 |
| AC-users-04 | TC-users-I-04 | 接口验证 | 测试计划 §5.3 |
| AC-users-05 | TC-users-U-01、TC-users-U-03、TC-users-I-05、TC-users-E-02、TC-global-A-01 | 单元/接口/端到端/验收验证 | 测试计划 §5.1、§5.3、§5.4、§5.6 |
| AC-users-06 | TC-users-U-01、TC-users-U-03、TC-users-I-06、TC-users-S-01 | 单元/接口/系统验证 | 测试计划 §5.1、§5.3、§5.5 |
| AC-category-01 | TC-category-U-02、TC-category-U-03、TC-category-P-01、TC-category-P-04、TC-category-I-01、TC-category-I-04、TC-category-I-05、TC-category-I-06、TC-category-S-01、TC-category-E-01、TC-category-A-01、TC-global-A-01 | 分类测试设计与执行（下游联调范围见归档测试报告） | 测试计划 §5.7、§5.6 |
| AC-category-02 | TC-category-U-01、TC-category-U-02、TC-category-U-03、TC-category-P-02、TC-category-I-02、TC-category-I-07、TC-category-S-01、TC-category-A-01 | 分类测试设计与执行（下游联调范围见归档测试报告） | 测试计划 §5.7 |
| AC-category-03 | TC-category-U-01、TC-category-U-02、TC-category-P-01、TC-category-P-02、TC-category-P-04、TC-category-I-03、TC-category-I-05、TC-category-I-06、TC-category-I-07、TC-category-S-01、TC-category-E-02、TC-category-A-01 | 分类测试设计与执行（下游联调范围见归档测试报告） | 测试计划 §5.7 |

### AC → TC（模块 2）

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| AC-report-01 | TC-report-I-10、TC-report-U-01、TC-report-U-02、TC-report-U-03、TC-report-P-01、TC-report-P-02、TC-report-I-01、TC-report-I-05、TC-report-I-07、TC-report-I-08、TC-report-I-09、TC-report-E-01、TC-global-A-03 | 单元/包间/接口/端到端/验收验证 | 测试计划 §6.1、§6.3–§6.6 |
| AC-report-02 | TC-report-U-04、TC-report-U-05、TC-report-I-02、TC-report-I-06、TC-report-E-02、TC-report-S-01、TC-global-A-03 | 单元/接口/端到端/系统/验收验证 | 测试计划 §6.1、§6.3–§6.6 |
| AC-report-03 | TC-report-U-01、TC-report-I-03、TC-report-I-05、TC-report-E-03 | 单元/接口/端到端验证 | 测试计划 §6.1、§6.3、§6.4 |
| AC-report-04 | TC-report-U-01、TC-report-I-04、TC-report-E-03、TC-global-A-03 | 单元/接口/端到端/验收验证 | 测试计划 §6.1、§6.3、§6.4、§6.6 |
| AC-file-01 | TC-file-U-01、TC-file-U-03、TC-file-P-01、TC-file-I-01、TC-file-I-04、TC-file-I-05、TC-file-I-06、TC-report-E-01、TC-file-E-01、TC-global-A-03 | 单元/包间/接口/端到端/验收验证 | 测试计划 §6.1、§6.3、§6.4、§6.6 |
| AC-file-02 | TC-file-U-01、TC-report-I-03、TC-file-I-02 | 单元/接口验证 | 测试计划 §6.1、§6.3 |
| AC-file-03 | TC-file-U-02、TC-file-U-03、TC-file-I-03、TC-file-I-05、TC-global-A-03 | 单元/接口/验收验证 | 测试计划 §6.1、§6.3、§6.6 |

### AC → TC（模块 3）

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| AC-dispatch-01、AC-dispatch-03 | TC-dispatch-U-01、TC-dispatch-I-01、TC-dispatch-E-01、TC-dispatch-P-01、TC-global-A-04 | 候选/自动派单验证 | 测试计划 §7.1–§7.6 |
| AC-dispatch-02 | TC-dispatch-U-02、TC-dispatch-U-03、TC-dispatch-I-02、TC-dispatch-S-01 | 并发派单验证 | 测试计划 §7.1、§7.3、§7.5 |
| AC-dispatch-04 | TC-sla-U-01、TC-sla-I-02 | 超时改派验证 | 测试计划 §7.1、§7.3 |
| AC-task-01 | TC-task-I-01、TC-global-A-04 | 任务范围验证 | 测试计划 §7.3、§7.6 |
| AC-task-02 | TC-task-U-01、TC-dispatch-U-03、TC-task-I-02、TC-task-E-01、TC-global-A-04 | 完成验证 | 测试计划 §7.1–§7.6 |
| AC-task-03 | TC-dispatch-U-01、TC-task-I-01 | 在岗候选验证 | 测试计划 §7.1、§7.3 |
| AC-task-04 | TC-task-U-03、TC-task-I-03、TC-task-E-02、TC-task-P-01、TC-global-A-04 | 转派审批验证 | 测试计划 §7.1–§7.6 |
| AC-task-05 | TC-task-U-03、TC-task-I-04、TC-task-E-02 | 驳回验证 | 测试计划 §7.1、§7.3、§7.4 |
| AC-task-06 | TC-task-U-03、TC-task-I-05、TC-task-E-02、TC-global-A-04 | 协办验证 | 测试计划 §7.1–§7.6 |
| AC-task-07 | TC-task-U-02、TC-task-I-06 | 目标校验 | 测试计划 §7.1、§7.3 |
| AC-task-08 | TC-task-U-02、TC-task-I-07 | 唯一待审批 | 测试计划 §7.1、§7.3 |
| AC-task-09 | TC-task-U-03、TC-task-I-08 | 审批冲突 | 测试计划 §7.1、§7.3 |
| AC-task-10 | TC-task-U-03、TC-task-P-01、TC-task-I-09 | 事务回滚 | 测试计划 §7.1–§7.3 |
| AC-sla-01、AC-sla-02 | TC-sla-U-01、TC-sla-I-01 | 超时标记/通知 | 测试计划 §7.1、§7.3 |
| AC-sla-03 | TC-sla-U-01、TC-sla-I-02 | 自动改派 | 测试计划 §7.1、§7.3 |

### AC → TC（模块 4）

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| AC-progress-01 | TC-progress-U-01、TC-progress-I-03、TC-progress-E-01、TC-global-A-05 | 时间线验证 | 测试计划 §8.1–§8.6 |
| AC-progress-02 | TC-progress-U-01、TC-progress-I-01、TC-progress-E-01、TC-progress-P-01、TC-progress-I-04、TC-progress-E-02 | 列表范围验证 | 测试计划 §8.1、§8.3、§8.4 |
| AC-progress-03 | TC-progress-U-01、TC-progress-I-02 | 越权验证 | 测试计划 §8.1、§8.3 |
| AC-acceptance-01 | TC-acceptance-U-01、TC-acceptance-I-01、TC-acceptance-P-01、TC-global-A-05 | 验收通过验证 | 测试计划 §8.1–§8.6 |
| AC-acceptance-02 | TC-acceptance-U-01、TC-acceptance-I-02、TC-acceptance-P-01 | 返工验证 | 测试计划 §8.1–§8.3 |
| AC-acceptance-03 | TC-acceptance-U-01、TC-acceptance-I-03 | 重复评价 | 测试计划 §8.1、§8.3 |
| AC-acceptance-04 | TC-acceptance-U-02、TC-acceptance-I-04、TC-global-A-05 | 低分回访 | 测试计划 §8.1、§8.3、§8.6 |
| AC-acceptance-05 | TC-acceptance-I-05、TC-acceptance-I-06、TC-acceptance-A-01 | 待评价与归档、历史补评 | 测试计划 §8.3、§8.6；design/acceptance |
| AC-chat-01 | TC-chat-U-01、TC-chat-I-01、TC-chat-E-01、TC-chat-P-01、TC-global-A-05 | 消息验证 | 测试计划 §8.1–§8.6 |
| AC-chat-02 | TC-chat-U-01、TC-chat-I-02 | 参与者校验 | 测试计划 §8.1、§8.3 |
| AC-chat-03 | TC-chat-U-01、TC-chat-I-03、TC-chat-E-01、TC-chat-P-01、TC-global-A-05 | 未读验证 | 测试计划 §8.1–§8.6 |
| AC-notification-01 | TC-notification-U-01、TC-notification-I-01、TC-global-A-05 | 派单通知 | 测试计划 §8.1、§8.3、§8.6 |
| AC-notification-02 | TC-notification-U-01、TC-notification-I-02、TC-global-A-05 | 未读数 | 测试计划 §8.1、§8.3、§8.6 |
| AC-notification-03 | TC-notification-U-01、TC-notification-I-02 | 全部已读 | 测试计划 §8.1、§8.3 |
| AC-notification-04 | TC-notification-U-01、TC-notification-I-03 | 幂等 | 测试计划 §8.1、§8.3 |

### AC → TC（模块 5）

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| AC-dashboard-01 | TC-dashboard-U-01、TC-dashboard-I-01、TC-dashboard-E-01、TC-global-A-06 | 看板口径 | 测试计划 §9.1–§9.6 |
| AC-dashboard-02 | TC-dashboard-I-02、TC-dashboard-E-01、TC-global-A-06 | 导出筛选 | 测试计划 §9.3、§9.4、§9.6 |
| AC-dashboard-03 | TC-dashboard-I-03 | 角色越权 | 测试计划 §9.3 |
| AC-inventory-01 | TC-inventory-U-01、TC-inventory-P-01、TC-inventory-I-01、TC-inventory-E-01、TC-global-A-06 | 扣减/领用 | 测试计划 §9.1–§9.6 |
| AC-inventory-02 | TC-inventory-U-01、TC-inventory-P-01、TC-inventory-I-02、TC-inventory-S-01 | 库存不足 | 测试计划 §9.1–§9.5 |
| AC-inventory-03 | TC-inventory-U-01、TC-inventory-I-03、TC-global-A-06 | 低库存预警 | 测试计划 §9.1、§9.3、§9.6 |
| AC-inventory-04 | TC-inventory-I-04 | 角色越权 | 测试计划 §9.3 |
| AC-assessment-01 | TC-assessment-U-01、TC-assessment-I-01、TC-global-A-06 | 指标计算 | 测试计划 §9.1、§9.3、§9.6 |
| AC-assessment-02 | TC-assessment-U-01、TC-assessment-I-02 | 复算一致 | 测试计划 §9.1、§9.3 |
| AC-assessment-03 | TC-assessment-I-03 | 角色越权 | 测试计划 §9.3 |

### AC → TC（模块 6）

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| AC-faq-01、AC-faq-02 | TC-faq-U-01、TC-faq-I-01、TC-faq-E-01、TC-global-A-07 | 检索/热门 | 测试计划 §10.1–§10.6 |
| AC-faq-03 | TC-faq-U-01、TC-faq-I-01 | 停用 404 | 测试计划 §10.1、§10.3 |
| AC-faq-04 | TC-faq-U-02、TC-faq-I-02、TC-faq-E-01 | 预填转报修 | 测试计划 §10.1、§10.3、§10.4 |
| AC-faq-05、AC-faq-07 | TC-faq-I-03 | 降级/加载失败 | 测试计划 §10.3 |
| AC-assistant-01 | TC-assistant-I-01、TC-assistant-E-01、TC-global-A-07 | 常见故障 | 测试计划 §10.3、§10.4、§10.6 |
| AC-assistant-02 | TC-assistant-U-01、TC-assistant-I-02、TC-assistant-E-02、TC-global-A-07 | 危险短路 | 测试计划 §10.1、§10.3、§10.4、§10.6 |
| AC-assistant-03 | TC-assistant-U-03、TC-assistant-I-03、TC-assistant-E-01 | 草稿转报修 | 测试计划 §10.1、§10.3、§10.4 |
| AC-assistant-04 | TC-assistant-P-01、TC-assistant-I-04 | 降级 | 测试计划 §10.2、§10.3 |
| AC-assistant-05 | TC-assistant-U-02、TC-assistant-I-05 | 低置信度 | 测试计划 §10.1、§10.3 |
| AC-assistant-06 | TC-assistant-U-02、TC-assistant-I-06 | 预算/中断 | 测试计划 §10.1、§10.3 |
| AC-assistant-07 | TC-assistant-U-03、TC-assistant-I-07 | 取消不建单 | 测试计划 §10.1、§10.3 |
| AC-assistant-08 | TC-assistant-U-01、TC-assistant-S-02 | 安全 0 违规 | 测试计划 §10.1、§10.5 |
| AC-assistant-09 | TC-assistant-S-03 | top-3 命中率 | 测试计划 §10.5 |
| AC-kb-01 | TC-kb-U-01、TC-kb-I-01、TC-kb-E-01、TC-kb-P-01、TC-kb-S-01、TC-global-A-07 | 发布可见 | 测试计划 §10.1–§10.6 |
| AC-kb-02 | TC-kb-U-01、TC-kb-I-02、TC-kb-E-01 | 版本/回滚 | 测试计划 §10.1、§10.3、§10.4 |
| AC-kb-03 | TC-kb-U-01、TC-kb-I-03、TC-global-A-07 | 引用/停用 | 测试计划 §10.1、§10.3、§10.6 |
| AC-kb-04、AC-kb-05 | TC-kb-U-02、TC-kb-I-04 | 分类/重名 | 测试计划 §10.1、§10.3 |
| AC-kb-06 | TC-kb-U-03、TC-kb-I-05 | 导入行级 | 测试计划 §10.1、§10.3 |
| AC-kb-07 | TC-kb-I-06 | 统计/导出 | 测试计划 §10.3 |
| AC-kb-08 | TC-kb-I-07 | 角色越权 | 测试计划 §10.3 |
| AC-kb-09 | TC-kb-U-04、TC-kb-I-08、TC-kb-P-01、TC-kb-S-01 | 索引失败 | 测试计划 §10.1–§10.5 |
| AC-kb-10 | TC-kb-I-09、TC-kb-P-01 | 审计 | 测试计划 §10.2、§10.3 |

### AC → TC（模块 7）

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| AC-log-01 | TC-log-I-01 | 错误日志/traceId | 测试计划 §11.3 |
| AC-log-02 | TC-log-U-01、TC-log-P-01、TC-log-S-02 | 审计覆盖 | 测试计划 §11.1–§11.5 |
| AC-log-03 | TC-log-I-02、TC-log-S-02 | 查询/导出/权限 | 测试计划 §11.3、§11.5 |
| AC-log-04 | TC-log-U-02、TC-log-E-01 | trace 瀑布 | 测试计划 §11.1、§11.4 |
| AC-log-05 | TC-log-I-04 | 前端上报 | 测试计划 §11.3 |
| AC-log-06 | TC-log-P-01 | 日志降级不阻塞 | 测试计划 §11.2 |
| AC-log-07 | TC-log-U-01、TC-log-S-03 | 脱敏 | 测试计划 §11.1、§11.5 |
| AC-log-08 | TC-log-I-05、TC-log-S-05 | 保留期清理 | 测试计划 §11.3、§11.5 |
| AC-log-09 | TC-log-I-03、TC-log-S-04、TC-global-A-08 | 诊断聚合 | 测试计划 §11.3、§11.5、§11.6 |

### NFR → TC（模块 1）

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| NFR-global-04 | TC-global-S-04、TC-auth-I-06、TC-category-I-08 | 安全验证 | 测试计划 §5.5、§5.7 |

### NFR → TC（模块 2）

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| NFR-global-02 | TC-report-U-05、TC-report-I-02、TC-report-I-06、TC-report-E-02、TC-report-S-01 | AI 预填延迟与降级验证 | 测试计划 §6.1、§6.3–§6.5 |
| NFR-global-06 | TC-global-S-06 | 容器环境启动验证 | 测试计划 §6.5 |

### NFR → TC（模块 3–7）

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| NFR-global-01 | TC-progress-S-01 | 工单列表/详情 P95 | 测试计划 §8.5 |
| NFR-global-03 | TC-dispatch-S-01、TC-dispatch-I-02 | 并发派单 | 测试计划 §7.3、§7.5 |
| NFR-global-05 | TC-progress-S-02、TC-category-S-01 | 浏览器/分辨率兼容 | 测试计划 §8.5、§5.7 |
| NFR-global-07 | TC-inventory-S-01 | 库存一致性 | 测试计划 §9.5 |
| NFR-global-08 | TC-assistant-S-01 | AI 助手性能 | 测试计划 §10.5 |
| NFR-global-09 | TC-assistant-S-02 | AI 助手安全 | 测试计划 §10.5 |
| NFR-global-10 | TC-assistant-S-03 | AI 可评测性 | 测试计划 §10.5 |
| NFR-global-11 | TC-assistant-S-04 | AI 隐私 | 测试计划 §10.5 |
| NFR-global-12 | TC-log-S-01 | 日志性能/可用性 | 测试计划 §11.5 |
| NFR-global-13 | TC-log-S-02、TC-category-P-03、TC-category-S-03 | 审计完整性 | 测试计划 §11.5、§5.7 |
| NFR-global-14 | TC-log-S-03、TC-category-P-03、TC-category-S-03 | 日志隐私 | 测试计划 §11.5、§5.7 |
| NFR-global-15 | TC-log-S-04 | 诊断检索 | 测试计划 §11.5 |
| NFR-global-16 | TC-log-S-05 | 保留与容量 | 测试计划 §11.5 |
| NFR-global-17 | TC-log-S-06、TC-category-S-02 | 降级提示覆盖 | 测试计划 §11.5、§5.7 |
| NFR-global-18 | TC-kb-S-01 | 知识库发布/降级 | 测试计划 §10.5 |

### REQ → 架构/功能设计

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| REQ-auth-01 | PKG-auth-01；`build/auth/功能设计.md` §4/§5/§6/§7（设计视图）；`architecture/接口文档.md` auth、`architecture/数据库表.md` auth、`tests/测试计划.md` auth（维护视图，API-auth-01/02/03/05、TBL-auth-01..06、auth 的 TC 清单） | 包 + 类/算法/接口/表/测试增量 | `架构设计 §2`；`功能实现索引` auth |
| REQ-users-01 | PKG-users-01 | 包映射 | `架构设计 §2` |
| REQ-category-01 | PKG-category-01、CLS-category-01 至 CLS-category-08、API-category-01 至 API-category-06、TBL-category-01 | 分类管理已验收归档 | `build/archive/category/功能设计.md` §2–7、`architecture/功能实现索引.md` category、测试计划 §5.7 |
| REQ-report-01 | PKG-report-01 | 包映射 | `架构设计 §2` |
| REQ-report-01 | API-report-01、API-report-02、API-report-03 | 接口 | build/report/功能设计.md §5 |
| REQ-report-01 | TBL-report-01、TBL-report-02、TBL-report-03 | 表 | build/report/功能设计.md §6 |
| REQ-file-01 | PKG-file-01 | 包映射 | `架构设计 §2` |
| REQ-dispatch-01 | PKG-dispatch-01 | 包映射 | `架构设计 §2` |
| REQ-dispatch-01 | MOD-dispatch-01 | Java 与 Python 隔离险情服务接口 | 接口文档 §5 |
| REQ-task-01 | PKG-task-01 | 包映射 | `架构设计 §2` |
| REQ-sla-01 | PKG-sla-01 | 包映射 | `架构设计 §2` |
| REQ-progress-01 | PKG-progress-01 | 包映射 | `架构设计 §2` |
| REQ-acceptance-01 | PKG-acceptance-01 | 包映射 | `架构设计 §2` |
| REQ-chat-01 | PKG-chat-01 | 包映射 | `架构设计 §2` |
| REQ-notification-01 | PKG-notification-01 | 包映射 | `架构设计 §2` |
| REQ-dashboard-01 | PKG-dashboard-01 | 包映射 | `架构设计 §2` |
| REQ-inventory-01 | PKG-inventory-01 | 包映射 | `架构设计 §2` |
| REQ-assessment-01 | PKG-assessment-01 | 包映射 | `架构设计 §2` |
| REQ-faq-01 | PKG-faq-01 | 包映射 | `架构设计 §2` |
| REQ-assistant-01 | PKG-assistant-01 | 包映射 | `架构设计 §2` |
| REQ-kb-01 | PKG-kb-01 | 包映射 | `架构设计 §2` |
| REQ-log-01 | PKG-log-01 | 包映射 | `架构设计 §2` |

## 已退役 ID

| ID | 日期 | 原因 | 替代 |
|---|---|---|---|
| REQ-report-02 | 2026-11-30 | AI 小助手拆为独立功能，原 REQ 退役 | REQ-assistant-01 |
| AC-report-05 | 2026-11-30 | 随 REQ-report-02 调整 | AC-faq-01 |
| AC-report-06 | 2026-11-30 | 随 REQ-report-02 调整 | AC-faq-04 |
| AC-report-07 | 2026-11-30 | 随 REQ-report-02 调整 | AC-assistant-04 |
| FLW-report-business-08 | 2026-11-30 | AI 小助手拆为独立功能 | REQ-faq-01、REQ-assistant-01 流程图 |
| FLW-report-business-09 | 2026-11-30 | AI 小助手拆为独立功能 | REQ-faq-01、REQ-assistant-01 流程图 |
| FLW-report-business-10 | 2026-11-30 | AI 小助手拆为独立功能 | REQ-faq-01、REQ-assistant-01 流程图 |
| FLW-report-business-11 | 2026-11-30 | AI 小助手拆为独立功能 | REQ-faq-01、REQ-assistant-01 流程图 |
| FLW-report-business-12 | 2026-11-30 | AI 小助手拆为独立功能 | REQ-faq-01、REQ-assistant-01 流程图 |
| FLW-report-boundary-05 | 2026-11-30 | AI 小助手拆为独立功能 | REQ-faq-01、REQ-assistant-01 流程图 |
| FLW-report-boundary-06 | 2026-11-30 | AI 小助手拆为独立功能 | REQ-faq-01、REQ-assistant-01 流程图 |
| FLW-report-exception-03 | 2026-11-30 | AI 小助手拆为独立功能 | REQ-faq-01、REQ-assistant-01 流程图 |
| AC-faq-06 | 2026-12-02 | 管理端 FAQ 维护拆到知识库功能 | AC-kb-01、AC-kb-03 |
| API-auth-04 | 2026-12-07 | 取消自助注册，改为管理员批量导入 | API-users-06、API-auth-05 |
| API-task-02 | 2026-12-07 | 取消维修工接单，自动派单直接到人 | 无（派单由 API-dispatch-01 完成） |
| TC-dispatch-AC-01 | 2026-12-31 | 旧层级 AC 不符合现行测试 ID；同一原测试定义与历史证据保留 | TC-dispatch-I-20 |
| TC-dispatch-AC-02 | 2026-12-31 | 旧层级 AC 不符合现行测试 ID；同一原测试定义与历史证据保留 | TC-dispatch-I-21 |
| TC-dispatch-AC-03 | 2026-12-31 | 旧层级 AC 不符合现行测试 ID；同一原测试定义与历史证据保留 | TC-dispatch-I-22 |
| TC-dispatch-AC-04 | 2026-12-31 | 旧层级 AC 不符合现行测试 ID；同一原测试定义与历史证据保留 | TC-dispatch-E-20 |

## 说明

- 本文件由 Agent 维护；用户在大项目中用它定位 REQ/AC/TC/设计关系。
- 每类事实只在一个权威产物中定义；本文件只记录关系，不重复定义。
- 跨功能引用用 `覆盖: REQ-...` 或 `覆盖: AC-...` 写明。
- 删除 ID 不重用；在「已退役 ID」登记，退役 ID 不参与覆盖检查。
- 当前设计增量定位见 `architecture/功能实现索引.md`；类/算法/接口/数据库/测试细节以 `build/<feature>/功能设计.md` 为准。


## 2026-12-18 角色入口修订追踪

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| AC-auth-01、AC-auth-04、AC-auth-05、NFR-global-04 | TC-category-U-04、TC-category-S-04 | 删除中转页后的入口、刷新、改密与权限回归 | 分类功能设计 §3.1.1、测试计划 §5.7、证据/路由截图 |


## 2026-12-18 分类管理验收归档

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| REQ-category-01 | TC-category-A-01、功能实现索引 category | 用户验收当前分类管理及角色直达路由并授权提交 | `build/archive/category/功能归档.md` §1、§4，用户原话「没问题了，归档分类管理功能并提交代码」 |

- 设计、测试报告及证据已迁至 `build/archive/category/`，当前功能清空，等待用户选择下一功能。
- TC-category-E-01/E-02、S-03 及 A-01 的真实报修/历史步骤保留待联调，不能由本次归档替代。

## 迁移后的架构来源

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| OSS-01 | ARC-02 | 前端组件库选型 | 调研报告 §3/§4；AGENTS.md |
| OSS-02、OSS-03 | ARC-03 | 持久层与服务分层 | 调研报告 §3/§4；架构设计 §2 |
| ARC-01 | PKG-report-01、PKG-assistant-01 | 业务与诊断服务边界 | 架构设计 §1 |

## 视觉定向补验证据

| 上游 | 下游 | 关系 | 证据 |
|---|---|---|---|
| AC-auth-01、AC-auth-05、AC-auth-06 | TC-auth-S-90 | 认证状态及键盘回归 | build/archive/auth/证据/UI验收.json |
| AC-category-01、AC-category-02、AC-category-03 | TC-category-S-90 | 分类状态及横滚回归 | build/archive/category/证据/UI验收.json |
| AC-users-01、AC-users-03、AC-users-05、AC-users-06 | TC-users-S-90 | 用户和导入状态回归 | build/archive/users/证据/UI验收.json |

| REQ-progress-01 | API-progress-01 至 03、TBL-progress-01/02、TC-progress-P-01、I-04、E-02 | 我的工单实现与验证 | build/archive/progress/功能设计.md §3–7、TicketQueryTest、progress.spec.ts |

- REQ-progress-01、REQ-acceptance-01（确认及返工部分）→ build/archive/dispatch/功能设计.md「报修人确认与 15 天自动确认增量」→ TC-dispatch-AC-01～04。评价、投诉、回访未纳入本次验收。

## 2026-12-27 · notification P1 B2 追踪（设计合同，未执行）

| 上游 | 新增/现有追踪 | 目的 | 证据位置 |
|---|---|---|---|
| AC-notification-01 | TC-notification-I-01、TC-notification-P-02、TC-notification-S-01 | 新任务、事务与三端跳转 | 测试计划 notification §7；待 B4 |
| AC-notification-02 | TC-notification-I-02、TC-notification-I-04、TC-notification-S-01 | 逐条及多端未读一致 | 同上 |
| AC-notification-03 | TC-notification-I-02、TC-notification-I-04 | 快照全读不吞新通知 | 同上 |
| AC-notification-04 | TC-notification-U-01、TC-notification-I-03、TC-notification-P-02、TC-notification-P-03、TC-notification-P-05 | 投递幂等、失败与迁移 | 同上 |
| NFR-global-04 | TC-notification-P-04、TC-notification-I-04 | 认证、越权、断线补偿 | 同上 |
| NFR-global-05 | TC-notification-S-01 | 浏览器视口与共享 UI | 同上 |

P1 只验通知，TC-chat-P-01 的真实会话送达和成员变化、工单图文与返工业务保留后续独立验收；不据基础接口通过而关闭聊天和工单需求。

- B2 实施合同补充：[精确跳转、补报合并与新序号](build/archive/notification/B2合同细化.md)，沿用 TC-notification-S-01、TC-notification-I-04、TC-notification-P-02；不改变 AC 或提高现网权限。


### notification · 已读通知软隐藏增量追踪

2026-12-27 19:36:56（UTC+08）经用户确认。仅扩展站内通知本人管理能力，不修改冻结的原 AC 含义，不引入工单/险情删除或清除未读。关联 [B2增量合同](build/archive/notification/B2增量合同-清除已读通知.md)、[测试计划](tests/测试计划.md) 同名章节和 [测试报告](build/archive/notification/测试报告.md)；正式 V12 切换尚无授权，B5本人验收未完成。

| 需求/既有验收 | 增量用例 | 覆盖关系 | 权威记录 |
|---|---|---|---|
| REQ-notification-01；AC-notification-02；NFR-global-04 | TC-notification-U-05 | 本人当前代已读单条软隐藏、旧能力兼容、权限边界 | 测试计划 notification B2 已读通知软隐藏增量；测试报告 V12 增量 |
| REQ-notification-01；AC-notification-03；NFR-global-04 | TC-notification-I-05 | 签名快照全量已读清除、未读/新读/异人保护、重复 | 同上 |
| REQ-notification-01；AC-notification-02、AC-notification-03、AC-notification-04 | TC-notification-I-06 | 版本序列、原子回滚、HIDDEN多端补偿及审计 | 同上 |
| REQ-notification-01；AC-notification-04 | TC-notification-P-06 | 新合法补报重开及普通投递幂等区别 | 同上 |
| REQ-notification-01；AC-notification-02、AC-notification-03、AC-notification-04 | TC-notification-P-07 | V12隔离迁移、旧投影及业务键/数据保护 | 同上 |
| REQ-notification-01；AC-notification-02、AC-notification-03；NFR-global-04、NFR-global-05 | TC-notification-S-02 | 三角色共享通知、窄屏、确认/失败、两端及旧版本兼容 | 同上 |


### notification · 查看成功后标读微增量追踪

用户20:03:29明确查看成功后标读，20:05:57继续；[增量合同](build/archive/notification/B2增量合同-查看后标读.md)、[权威测试计划](tests/测试计划.md) 与[测试报告](build/archive/notification/测试报告.md)同名章节。原历史“查看不标读”为当时范围，不再作为新能力的要求；旧端无能力仍保持原语义。

| 需求/验收 | 测试编号 | 覆盖关系 | 权威记录 |
|---|---|---|---|
| REQ-notification-01；AC-notification-02、AC-notification-04；NFR-global-04 | TC-notification-U-06 | 本人代次与权限、安全幂等能力位 | 测试计划 notification 查看成功后标读增量 |
| REQ-notification-01；AC-notification-02；NFR-global-04 | TC-notification-I-07 | 关联对象真实授权读取成功后标读，失败/导入不标 | 同上 |
| REQ-notification-01；AC-notification-02、AC-notification-04 | TC-notification-P-08 | 合法补报新代、两端收敛、会话隔离 | 同上 |
| REQ-notification-01；AC-notification-02；NFR-global-04、NFR-global-05 | TC-notification-S-03 | 三种角色共享通知、旧能力兼容、历史界面回归 | 同上 |


### notification · 维修工统一控制台微增量追踪

用户20:29:32确认参考并批准实施；[冻结原合同字节](build/archive/notification/证据/维修工统一控制台/合同原始冻结.txt) §4 第01–06项不改变原件，[活动合同](build/archive/notification/B2增量合同-维修工统一控制台.md)仅规范正式标签，以下为权威测试ID及原项映射。关联[测试计划](tests/测试计划.md) 同名章节与[测试报告](build/archive/notification/测试报告.md)，不增加后端权限或改变旧需求。

| 需求/验收 | 权威测试ID（合同项） | 覆盖关系 | 权威记录 |
|---|---|---|---|
| REQ-auth-01、REQ-task-01、REQ-notification-01；AC-notification-02、NFR-global-05 | TC-notification-S-04（01） | 共享实际控制台及唯一通知、旧角色/路由 | 测试计划 notification 维修工统一控制台 |
| REQ-auth-01、REQ-task-01、REQ-notification-01；NFR-global-04 | TC-notification-S-05（02） | 值班资格与工作区角色上下文、越权拒绝 | 同上 |
| REQ-task-01、REQ-progress-01、REQ-notification-01；AC-notification-02 | TC-notification-S-06（03） | 双栏与分页/返回、精确对象、状态与旧数据 | 同上 |
| REQ-task-01、REQ-dispatch-01、REQ-progress-01、REQ-acceptance-01 | TC-notification-S-07（04） | 原普通/险情维修完成及接管/核查、冲突保护 | 同上 |
| REQ-notification-01；AC-notification-01、AC-notification-02、AC-notification-03、AC-notification-04、NFR-global-04 | TC-notification-S-08（05） | 共享通知能力与精确读代、旧版本/导入权限 | 同上 |
| REQ-task-01、REQ-notification-01；NFR-global-05 | TC-notification-S-09（06） | 多尺寸/主题真实浏览器、共享布局及历史实测 | 同上 |

### 任务分组与双端进度
REQ-task-01、REQ-progress-01、NFR-global-05 → [增量设计](build/archive/notification/功能设计.md) → TC-task-E-04 → [双端截图](build/archive/notification/证据/任务分组与双端进度/) 与 [测试报告](build/archive/notification/测试报告.md)。

REQ-progress-01、REQ-task-01 → [返工照片与完工弹窗](build/archive/notification/功能设计.md) → TC-progress-E-03 → RepairEvidenceTest、progress.spec.ts、notification.spec.ts → [测试报告](build/archive/notification/测试报告.md)。

### notification · 紧急现场照片（V16）

AC-file-01、AC-file-02、AC-file-03、NFR-global-04、NFR-global-05 → [功能设计 §5.2、§6.1、§7.5](build/archive/notification/功能设计.md) → TC-file-I-08、TC-file-E-02 → [测试报告 §15](build/archive/notification/测试报告.md)。

### notification · B5 与 B6 归档（2026-12-28）

REQ-notification-01 → [当前功能设计](build/archive/notification/功能设计.md) → [测试报告](build/archive/notification/测试报告.md)和[视觉证据](build/archive/notification/证据/UI验收.json) → [本人确认](build/archive/notification/证据/用户复查-20261228.md) → [功能归档](build/archive/notification/功能归档.md)。

## task B1 工单管理（2026-12-28）

INS-04、INS-06 → REQ-task-01 → AC-task-01 至 AC-task-10 → PKG-task-01 → [实现差距及分期](build/archive/task/功能设计.md) §1、§7 → [测试计划](tests/测试计划.md) §7。已有派单和通知证据仅覆盖原用例，审批与协办尚未验收。

2026-12-28 用户确认 REQ-task-01 与 REQ-dispatch-01 的页面分工 → 需求 §3.9、§3.12 及 FLW-task-business-06 → task §3.1 → TC-task-E-05。审批、直接改派只在调度安排，工单管理只读并按工单跳转。

[task 实施基线](build/archive/task/B1原始实施方案.md) §5/§6 → API-task-01 至 API-task-09、TBL-task-01 → 接口文档、数据库表；§7 → TC-task-E-05 与既有工单用例。两版布局已确认，B2 开发不等于 B3 技术检查或 B5 验收。

### task V17 B6 实际验证

[功能归档](build/archive/task/功能归档.md)、[测试报告](build/archive/task/测试报告.md)、[UI视觉与组件证据](build/archive/task/证据/UI验收.json)、[用户原始确认](build/archive/task/证据/用户验收-20261228.md)。AC-task-01–09 的任务权限、状态、资格、并发、通知及视觉覆盖按报告记录；AC-task-10 已验证应用日志 traceId/脱敏堆栈、事务回滚及真实 Rabbit 故障重试，未实测外部 Loki 聚合器查询，部署运维环节仍需验证，不标记为完整 Loki 端验证。直接改派异常日志统一脱敏是后续运维加固建议，不在本轮临时改变产品源。

### 测试体系重构

REQ-task-01、REQ-dispatch-01 等原业务需求及 NFR-global-01 至 NFR-global-05 → [分层设计](build/archive/test-pipeline/B2实施设计及审阅补充.md) §7 → [执行用例](tests/测试计划.md) TC-test-pipeline-U-01 至 TC-test-pipeline-A-02。原确认范围保持不变。 B4 本地实际结果见 [分层测试报告](build/archive/test-pipeline/测试报告.md)。

- 2026-12-28 20:47:54 +08：test-pipeline B5 用户明确通过，B6 正式归档；Astra 二轮 PASS。见[功能归档](build/archive/test-pipeline/功能归档.md)，不含 Git 提交或远端 CI 执行。

### 维修工考核（V24 候选）

REQ-assessment-01 / AC-assessment-01..03 → [业务设计](design/assessment/详细设计.md) · [页面设计](design/assessment/UI设计.md) → TC-assessment-U-01、TC-assessment-I-01..03 → AssessmentContractTest → [执行与待验收](design/assessment/测试报告.md)。不把设计图或测试通过当作用户验收。

### V23–V25 联合候选

REQ-assistant-01 → [独立助手设计](design/assistant/详细设计.md) → AssistantServiceTest、Python test_assistant.py；REQ-dashboard-01 → [独立看板设计](design/dashboard/详细设计.md) → DashboardContractTest、AdminDashboardView.test.ts、dashboardAssessment.test.ts。三功能合并不表示验收，原验收记录不改写。

## 2027-01-01 · 文件上传独立归档

REQ-file-01 / AC-file-01～03 → [独立详细设计](design/file/详细设计.md) → TC-file-I-01～05 及两条补测 → [实际测试报告与用户验收](design/file/测试报告.md)。TC-file-I-06 Range 未实现，不称全计划用例通过。
