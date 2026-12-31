# Repair AI

Python 3.12 内网服务。FastAPI 提供内部接口，LangGraph 编排工作流，LangChain 封装模型调用。服务的本机入口监听 127.0.0.1:18765，与现有 Java 测试适配器兼容。

## 安装与验证

在项目根目录用 Windows PowerShell 运行。运行、测试及开发工具的精确依赖锁分 Windows 与 Linux CPython 3.12 两份；原运行依赖版本不变。依赖从官方 PyPI 在干净 Windows 环境解析，使用已安装的发行包依赖元数据、PEP 508 平台标记递归求 Linux 闭包；Linux x86_64 CI 使用该锁。更新锁时须同步 pyproject.toml 并分别验证 pip check。

```powershell
Set-Location repair-ai
python -m venv .venv
.venv/Scripts/python.exe -m pip install -r requirements-win-py312.lock
.venv/Scripts/python.exe -m pip check
.venv/Scripts/python.exe -B scripts/check.py all
```

Linux:

```bash
cd repair-ai
python3.12 -m venv .venv
.venv/bin/python -m pip install -r requirements-linux-py312.lock
.venv/bin/python -m pip check
.venv/bin/python -B scripts/check.py all
```

入口 `scripts/check.py` 支持 `static`（Ruff 检查、格式、命名 N、现代语法 UP、公开 API 非空 docstring（D101/D102/D103/D106/D107/D419）、strict Mypy 全部 repair_ai 模块、Import Linter 真实导入图）与 `tests`（原 37 用例必须仍能收集、pytest 单元/集成/契约、JUnit 与覆盖率）；`all` 依次执行两组。
公开类、方法、显式构造方法、函数及公开嵌套类需使用中文编写有意义的 docstring，必要时说明输入、结果、异常或副作用；说明性代码注释同样使用中文，技术名称和工具指令保留原样。维护脚本与服务源码同等检查。仅 tests 目录可豁免缺失 docstring 的五项规则，不得使用空 docstring（D419）。中文规范由代码审查落实；现有 python-static 运行 Ruff 并阻断缺失或空 docstring，不判断注释语言，无需新增 CI job 或依赖。
核心语句覆盖率至少 85%、分支覆盖率至少 75%，按两种计数独立判定；真实评测守卫模块单独统计。默认结果目录为 `.quality/`，忽略于 Git。测试前替换成合成凭证和临时 dotenv、关闭追踪，pytest-socket 约束连接到最小回环地址，并禁止外部 DNS；供应商采用注入的 fake/mock transport。不需要真实 API Key 或业务服务器。
新 CI job `python-static` / `python-tests` 用同一入口和 Linux 锁，后者上传 JUnit、覆盖率 JSON 与分项摘要；独立 Java/H2 跨服务回放不属于常规 pytest，按下方专用命令执行。

## 本机启动

服务启动和 `evaluate_live_guarded.py` 自动读取项目目录下的 `repair-ai/.env`，当前工作目录不影响取值。同名进程环境变量优先。缺少本地文件时，可复制 `.env.example` 再填写本地值。`.env` 已被 Git 忽略。

| 配置项 | 用途 |
| --- | --- |
| `DEEPSEEK_API_URL` | 官方 HTTPS 请求地址，支持 `https://api.deepseek.com/chat/completions` 和 `https://api.deepseek.com/v1/chat/completions` |
| `DEEPSEEK_MODEL` | 模型名，默认 `deepseek-flash` |
| `DEEPSEEK_API_KEY` | DeepSeek 密钥，在本地填写或由环境注入 |
| `REPAIR_AI_TIMEOUT_SECONDS` | 既有险情分流请求超时，默认 2.5 秒 |
| `REPAIR_AI_EVAL_TIMEOUT_SECONDS` | 真实评测超时，默认 8 秒 |
| `REPAIR_AI_MODE` | 既有险情分流默认 `offline`，显式设为 `deepseek` 才启用该模型链路 |
| `REPAIR_ASSISTANT_MODE` | V23 诊断助手独立开关，默认 `offline`；仅此项设为 `deepseek` 不会启用险情分流 |
| `REPAIR_ASSISTANT_TIMEOUT_SECONDS` | V23 最多两次模型调用的共同总预算，默认 6.5 秒，要求大于 0 且不超过 7 秒 |
| `REPAIR_AGENT_TOKEN` | 本机服务令牌，Java 与 Python 配置相同值，与 DeepSeek 密钥分开 |

```powershell
.venv/Scripts/python.exe -B -m repair_ai
```

- `GET /health/live` 检查服务存活，`GET /health/ready` 检查本地依赖初始化。
- `GET /internal/v1/agent/smoke` 使用 Bearer 服务令牌，运行固定输入的离线模型自检，成功返回 `repair-ai-ready`。
- `POST /v1/triage` 使用 Bearer 服务令牌和 JSON 内容类型，接收 `category`、`siteOptions` 和 `description`。结果保留 Java 客户端需要的 `status`、`prediction`、`actual`、`latencyMs` 和 `httpStatus` 字段。

- `POST /internal/v1/assistant/turn` 使用同一内网 Bearer 服务令牌，接收脱敏描述、有限历史、重编码 JPEG 和 Java 已验证的知识候选；规划仅选择无参只读工具，每轮至多两次模型调用，不创建工单。

默认 `REPAIR_AI_MODE=offline`，自检使用本地模拟模型，险情分流回到待核查。V23 助手由 `REPAIR_ASSISTANT_MODE` 独立配置，默认离线降级；只有经明确授权的真实模型验证才设为 `deepseek`，并继续令 `REPAIR_AI_MODE=offline`，使用本机注入的 `DEEPSEEK_API_KEY`。不提交或打印真实凭据。

```powershell
.venv/Scripts/python.exe -B -m repair_ai --port 18765
```

## 分流回归

从 repair-ai 目录执行。H2 联调需要 Maven 和已下载的 Java 测试依赖，使用临时端口、随机服务令牌和内存数据库。

```powershell
.venv/Scripts/python.exe -B evaluate.py --offline --output offline-evaluation.json
.venv/Scripts/python.exe -B -m tests.test_h2_loopback
```

离线评测使用固定默认参数、合成工单和模拟模型回包，独立于本地配置。该评测验证请求、输出、超时、重复请求和失败转人工。其通过率属于契约证据。H2 联调使用实际 HTTP 服务和注入的模拟供应商。

需要实际调用时，在本地 `.env` 填写 `DEEPSEEK_API_KEY` 或用进程环境注入，随后显式运行以下命令。它只读取仓库中固定的合成工单集，逐项记录结果，并覆盖误报、漏报、待核查和延迟。使用新报告路径，每轮最多 33 次实际模型请求、不重试，首条失败或达到停止规则立即停止。旧 `evaluate.py --live --output <新路径>` 兼容委托同一守卫；没有报告路径直接拒绝。默认评测配置仅允许正式确认的 HTTPS 端点、deepseek-flash 及 8 秒评测预算，变化需重新确认。

```powershell
.venv/Scripts/python.exe -B evaluate_live_guarded.py --output deepseek-live-evaluation.json
```
