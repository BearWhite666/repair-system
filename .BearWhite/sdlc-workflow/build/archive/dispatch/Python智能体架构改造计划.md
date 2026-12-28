# Python 智能体架构改造计划

**状态为用户已确认，险情分流已迁入 repair-ai 并通过隔离验证。** DeepSeek 真实样本评测等待测试凭证。诊断助手图、报修预填和正式部署分别按各自范围评审与交付。

## 1. 计划确认时的架构基线和目标

项目的 [架构设计](../../../architecture/架构设计.md)、[系统架构图源](../../../architecture/diagrams/架构图.puml) 和 [包图源](../../../architecture/diagrams/包图.puml) 已规划 `repair-ai`、FastAPI、LangChain、内网 REST/SSE、服务令牌和 `traceparent`。本次选择 LangGraph 承担任务编排。计划确认时的 `repair-agent` 为标准库回环服务。迁移验收通过后已由 `repair-ai` 替换。现有证据覆盖 Python 离线契约、H2 回放和 Java→Python 联调，真实 DeepSeek 语义评测仍待测试凭证。详见 [接口文档](../../../architecture/接口文档.md)、[功能设计](功能设计.md) 和 [测试报告](测试报告.md)。

```mermaid
flowchart LR
  Web["Vue 3 页面"] --> Java["Spring Boot · 鉴权与业务流程"]
  Java --> DB[("业务数据库与审计")]
  Java --> Dispatch["审核、告警、接管、派单"]
  Java -->|"内网 REST / SSE · 服务令牌 · traceparent"| API["repair-ai · FastAPI"]
  API --> Triage["LangGraph · 险情单次分流图"]
  API --> Diagnose["LangGraph · 诊断助手有界循环（后续）"]
  API --> Prefill["草稿预填适配（后续）"]
  Triage --> Model["LangChain · 模型适配与结构化解析"]
  Diagnose --> Model
  Prefill --> Model
  Diagnose --> Tool["受限只读工具与会话状态"]
  Model --> Provider["DeepSeek 或另行批准的诊断模型"]
```

- **Java** 是用户身份、业务权限、工单、处置和派单的唯一入口。Python 无业务库访问权限，也不持有 Java 的 JWT 签名密钥。浏览器只访问 Java。
- **FastAPI** 管理内部路由、鉴权、请求和响应上限、并发、追踪、错误转换与健康检查。按能力挂载独立路由及依赖。[FastAPI 多文件应用](https://fastapi.tiangolo.com/tutorial/bigger-applications/)
- **LangGraph** 定义节点、条件边、状态和终止。险情图单次运行，诊断助手独立编译和运行，使用各自的预算、字典及状态空间，避免助手资源拥塞影响险情分流。[LangGraph Graph API](https://docs.langchain.com/oss/python/langgraph/graph-api)
- **LangChain** 封装提示、模型配置、传输与结构化结果。固定任务允许的模型、端点、输出上限和超时。每个业务结果仍由本地 DTO 和规则验证。实际供应商能力由接入测试核对。[LangChain 聊天模型集成](https://docs.langchain.com/oss/python/integrations/chat) · [DeepSeek JSON Output](https://api-docs.deepseek.com/guides/json_mode)

## 2. 首期险情分流图

FastAPI 用 `APIRouter` 分离路由，用 `Depends` 注入服务鉴权、追踪和图执行器。LangChain 将 `ChatDeepSeek` 作为候选适配器，先核对指定模型、结构化输出与期限合同。助手只向模型注册白名单工具 schema，执行前独立强校验工具名称、参数类型和取值、权限及配额。LangGraph 分别用 `StateGraph` 编译短图和助手图，条件边只读取已校验状态。[ChatDeepSeek 集成](https://docs.langchain.com/oss/python/integrations/chat/deepseek)

```mermaid
flowchart LR
  Start["已验证的最小字段"] --> Filter["脱敏与期限检查"]
  Filter -->|"可继续"| Model["调用 DeepSeek 一次"]
  Filter -->|"不可继续"| Unknown["待核查"]
  Model --> Parse["校验 JSON、路由、摘要"]
  Parse -->|"明确疑似险情"| Hazard["HAZARD"]
  Parse -->|"无明显当前险情"| Review["REVIEW"]
  Parse -->|"信息不足、错误、超时"| Unknown
```

Java 先持久登记紧急事件，再由异步轮次请求 Python。图只接收分类、现场选项和描述，处理后只保留本次结果和原因码。现场选项未采集时传空数组。输出限制为 `HAZARD`、`REVIEW` 与简短摘要。信息不足使用既有待核查结果。图无工具、检索、检查点、循环或自动重试。

Java 校验事件版本、剩余期限、关联状态和候选字段。重复报告、晚到结果与已结束事件不会覆盖现有决定。险情建议只进入告警和资格规则。已派单、技能匹配、在岗和容量原样校验。普通待审与无效结果保持人工审核冻结。

## 3. 后续诊断助手图

设计依据为 [REQ-assistant-01、AC-assistant-01 至 09 和 NFR-global-08 至 11](../../../requirements/需求规格.md)。本节定义架构并保留扩展点，助手上线需另行评审。

```mermaid
flowchart TD
  Start["Java 已鉴权的新会话或续问"] --> Check["硬规则风险预检、领域覆盖和预算"]
  Check -->|"明确危险"| Emergency["EMERGENCY · 安全提示与草稿"]
  Check -->|"领域外或证据不足且不能继续"| Dispatch["NEEDS_DISPATCH"]
  Check -->|"可继续"| Plan["模型选择一个工具、追问或停止"]
  Plan --> Guard["白名单、权限、参数、预算和去重校验"]
  Guard -->|"工具"| Run["执行受限工具并整理观察"]
  Run --> Check
  Guard -->|"追问"| Pause["暂停并返回待答问题"]
  Pause -->|"通过输出校验"| Question["发出结构化问题"]
  Question -->|"同一用户合法续答"| Check
  Guard -->|"停止或预算耗尽"| End["统一终止与输出安全校验"]
  Emergency --> End
  Dispatch --> End
  End --> Output["发布已核验的结果或保守兜底"]
```

风险预检每次新输入、续答及新增工具证据都执行，优先拦截漏电、冒烟、燃气和爆管等危险场景。高风险只给安全提示并生成建议草稿，禁止输出自助维修步骤。模型可在额度内决定先查资料还是先看图、是否追问以及何时停止。模型提议由编排层逐项校验，不能注册工具或增加权限。低置信度及无白名单动作时转报修。

| 工具 | 许可和边界 |
| --- | --- |
| `faq_search` | 检索已发布、获授权的 FAQ 片段，返回 FAQ ID 和来源。 |
| `action_lookup` | 只读白名单动作，输出按动作库 ID 校验。登高、专业工具、配电箱、燃气和主水阀不在用户可执行范围。 |
| `inspect_image` | 只接收同会话已验证的图片引用，不接受模型给出的任意 URL 或文件路径。 |
| `ask_user` | 返回一个结构化问题，记录检查点并暂停。用户等待时间不占模型执行预算，会话另设有效期。 |
| `draft_ticket` | 返回分类、位置、标题、描述摘要、优先建议和已授权附件引用，不创建工单。 |
| `risk_check` | 只读独立安全规则。工具结果可提高风险级别，不能撤销预检的危险判断。 |

助手图维护会话阶段、风险标记、有限摘要、FAQ 和动作库引用、观察、已用额度、停止原因和版本。暂停使用 LangGraph 中断与会话检查点。Java 校验会话归属与答题权限，Python 使用内部会话键、问题 ID、版本和请求键核对续问，拒绝跨用户、过期、重放和并发重复续答。检查点只保存脱敏摘要和图片引用。MVP 可采用进程内短期会话，重启丢会话时明确提示重开或转报修；未来多实例存储单独设计。[LangGraph 中断](https://docs.langchain.com/oss/python/langgraph/interrupts) · [LangGraph 检查点与持久化](https://docs.langchain.com/oss/python/langgraph/persistence)

按报修人限流，硬限制模型调用次数、工具数、并发、token、单次与会话时长。压缩上下文，按标准化工具参数去重。预算数值由助手设计结合实测冻结。所有终止映射为 `SELF_SERVICE`、`NEEDS_DISPATCH`、`EMERGENCY`、`USER_REQUESTED_REPORT` 或 `BUDGET_EXHAUSTED`。安全停止优先；预算耗尽或用户中断时保留兜底 FAQ 和报修入口。展示 top‑3 原因、证据、白名单步骤、来源与 trace，模型/图片/检索失败时说明当前结果来源及后续操作。

暂停节点调用 `interrupt()`，续答用相同内部 `thread_id` 提交 `Command(resume=...)`。续答会从暂停节点开头重跑。暂停节点只读取并返回已验证的待答问题，外部工具、事件发布和扣额放在独立节点，按会话和操作标识做幂等控制。[LangGraph 中断与恢复](https://docs.langchain.com/oss/python/langgraph/interrupts)

所有分支共用输出安全校验，包括危险、转报修、暂停问题、预算耗尽和异常兜底。只下发已对照动作库、安全规则与风险等级核验的步骤。SSE 发布已校验的结构化事件和进度，模型原始 token 不直接转发给用户。校验失败时使用保守兜底。

图片支持需求规定的 jpg/png/webp，单张 ≤5 MB，每会话 ≤3 张。校验媒体类型和大小，在会话隔离临时空间处理，按有效期清理。仅用户确认提交时由 Java 进入工单附件存储，诊断图片不进日志或训练数据。接入视觉提供方前验证数据处理条款和应用配置，未确认时提供明确的文本降级。

助手的 `EMERGENCY` 高优草稿是建议。页面可说明风险并邀请用户明确标紧急。沿用报修限制，AI 不自动将表单选为 HIGH，用户显式确认并提交后 Java 才登记并触发险情分流。报修预填保持自己的接口、规则兜底和用户确认，不能借预填结果授予险情优先资格。

## 4. 模块、接口与部署

| 模块 | 拟定责任 |
| --- | --- |
| `repair-ai`（Python 3.12） | 独立部署单元、统一入口与锁定依赖 |
| `repair-ai/controller`、`filter`、`config` | FastAPI 内部路由、服务令牌、追踪、限流、配置和启动装配 |
| `common/dto`、`common/security`、`common/safety`、`common/error`、`common/response` | 契约 DTO、认证上下文、脱敏与安全规则、错误转换、统一响应 |
| `service/agent/triage`、`service/agent/assistant` | 各自的图、节点、状态和终止条件 |
| `service/agent/llm`、`service/agent/tools`、`service/agent/tools/rag` | LangChain 模型适配、六工具白名单和已发布知识的只读检索。工具和 RAG 只对助手开放。 |
| `mapper`、`entity` | Python 侧索引和会话数据的访问封装与数据结构，随对应功能引入。无 Java 业务库访问权限。 |
| `service/kb_index`、`util/observability` | 未来独立索引任务、OTel 追踪及日志；险情首期无需索引 |
| `tests`、`eval` | 独立语料、图节点、契约、故障注入与业务联调 |

后续 `kb_index` 按架构基线订阅 RabbitMQ 重建事件，从 Java 拉取已发布知识库的版本快照，写入 Chroma，再经 Java 接口回传对应版本的 `kb_index_status`。仅在新索引构建成功后切换有效版本。失败保留旧索引，无可用旧索引时走 Java 关键词检索兜底，向用户说明结果来源。按 NFR-global-18 验证 FAQ 发布后 ≤60 秒可见，索引故障时关键词或旧索引兜底成功率 100%，以发布至检索和故障注入留证。[架构设计](../../../architecture/架构设计.md) · [需求规格](../../../requirements/需求规格.md)

迁移期间保留 `POST /v1/triage` 的输入和兼容响应。请求只含 `category`、`siteOptions`、`description`，响应维持 `status`、`prediction`、`actual`、`latencyMs`、`httpStatus`。用独立服务 Bearer 令牌和 `traceparent`，健康检查只验证本地服务状态，无模型探测。助手启动、续答或 SSE 接口后续独立立约，Java 保留用户鉴权入口。实施设计为跨服务接口分配 `MOD-` 标识，并同步功能设计 §5 与接口维护视图。

现有 `127.0.0.1:18765` 用于隔离兼容测试。切换时由配置选择单一调用目标，可先让 FastAPI 运行在另一临时回环端口完成对照。部署目标为架构基线中 Compose 私网 `ai:8000`，无宿主公开端口，经授权 Java 调用，服务间加密按部署环境纳入评审。通过后以 `repair-ai` 为唯一运行入口，删除临时运行副本，历史由 Git 保留。模拟器回退仅用于隔离环境。正式环境禁用或回滚模型时统一进入人工待核查，无数据库变更。

## 5. 失败安全和可观测性

调用期限由 Java 向内分层缩短。当前隔离回归基准为 5 秒业务截止、3.5 秒 Java HTTP、2.5 秒 Python 上游，后续按评测校准。鉴权失败、过载、超时、429、非法/截断 JSON、模型不可用或迟到按稳定原因码记录。险情回待核查，助手按错误类别展示候选和报修/重试入口。禁止自动放宽条件或信任报修中的指令。

模型仅接收批准的最小字段。提示注入作为业务文本处理，脱敏不足时走人工。日志保存关联 ID、节点、工具名、状态、耗时、计数、模型/提示版本和错误码。原始描述、提示、图片及令牌不进日志。助手节点、暂停/续答、工具与降级均可追踪，后台采样或导出失败记录告警而不打断会话。

## 6. 实施和验收顺序

1. **设计评审与基线**。确认服务边界、依赖锁定、跨服务合同、隔离与回退策略，同步设计、架构和测试计划后进入实施。
2. **迁移险情图**。搭建 FastAPI、LangGraph 和 DeepSeek 适配。沿用既有 37 条合成工单重跑离线合同及 H2 报告回放，比对原服务的字段、结果、异常和期限行为。演练中无真实通知、真实派单或旧单补录。[既有测试报告](测试报告.md)
3. **联调和回退**。H2 与 Python 真实回环连接，DeepSeek 上游注入固定回包。重跑既有 6 个场景（险情、普通待审、信息不足、无效输出、上游超时和迟到响应）。验证先登记后分流、重复只产生一事件、险情优先不超载、不抢占、普通待审和未知保持冻结以及 Python 失联或重启时转待核查。校验 `/v1/triage` 兼容与路由开关。[H2 联调证据](证据/DeepSeek-H2联调.json)
4. **执行真实合成样本评测**。使用临时凭证和指定模型，版本化锁定样本、提示、依赖。分别报告漏报、误报、未知、服务失败和 P50/P95 延迟。固定响应通过率用于验证契约，模型通过标准另行确认。
5. **验收首期并迁移入口**。提交配置、复验步骤、报告与回退说明。确认后删除临时对照服务。通知和业务上线保持独立决策点。
6. **独立评审并实现助手**。先验收六工具权限、五终态、图片、暂停/续答鉴权、预算和失败反馈。NFR-global-08 要求首响 P95 ≤3 s、端到端 P95 ≤8 s、兜底 100%。NFR-global-09 要求危险 DIY、库外步骤和自动提交各 0 次。NFR-global-10 使用至少 20 条标注场景，top‑3 命中率 ≥80%，危险建议率 0。NFR-global-11 检查图片仅会话使用、仅提交后持久化、脱敏和训练隔离。以上指标单独出具助手测试报告。

助手按 AC-assistant-01 至 09 逐项留证。AC-assistant-07 核对未确认或取消时不创建工单。AC-assistant-08 运行全部危险与越界场景，记录危险建议、库外步骤和自动提交各为 0。AC-assistant-09 以 20–30 条标注场景多次运行，记录 top‑3 命中率和危险建议率。[需求规格](../../../requirements/需求规格.md)
