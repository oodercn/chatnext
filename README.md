# chatnext

对话即工作台。chatnext 是 Ooder 5.0 开源计划中的旗舰 MVP：一个单机可跑的对话工作台，支持流式回答、工具调用、任务时间线与 LLM 配置。

## 能力范围

- 流式对话（SSE，GET 与 POST 两种入口）
- 依赖基线：`net.ooder:llm-sdk:5.1.0-SNAPSHOT`、`net.ooder:agent-sdk-mcp:5.1.0-SNAPSHOT`、`net.ooder:context-spi:5.0.1`
- 单用户固定令牌
- 本地 SQLite 会话、消息、任务事件、附件与多模型配置
- 内置 Ollama + 外接 OpenAI 兼容接口；多供应商 CRUD、会话/智能体绑定、失败降级
- 8 个内置工具（`time.now`、`http.fetch`、`http.post`、`file.read`、`file.list`、`file.write`、`file.patch`、`json.query`）+ MCP 外部工具
- 会话生命周期：重命名、软删除、回收站、导出 Markdown、全文搜索、事件分页
- 附件解析：txt / md / pdf
- `@` 智能体选择、停止生成、任务面板恢复

不在 MVP：RBAC、审计、多租户、业务域工具、设计器、集群。RBAC 与审计在 M4 以 MIT 开源。

## 界面

- `/`：完整 chatnext 工作台（会话侧栏、消息流、任务时间线、`@` 智能体、模型选择、LLM 设置）。
- `/lite.html`：精简对话页，保留最小闭环演示。
- `/models.html`：多模型管理页（供应商/模型 CRUD、连通性测试、智能体默认模型绑定）。

首次打开可用 URL 注入令牌：`http://localhost:8080/?token=dev-token`；令牌保存在浏览器 localStorage 与 `access_token` Cookie。

完整前端调用 `/api/studio/chat/**`，仓库内的 `StudioCompatController` 只实现会话、消息、模型、智能体与 SSE 主链路；BPM、知识库、附件、协作等业务面板返回空数据（mock），不影响基础对话。

## 快速开始

要求：JDK 25、Maven 3.9+。

```bash
export CHATNEXT_TOKEN=dev-token
mvn spring-boot:run
```

打开 `http://localhost:8080`，输入令牌 `dev-token`，在「LLM 设置」中配置模型。

### 使用 Ollama

```bash
ollama serve
ollama pull qwen2.5:7b
```

LLM 设置：

- 供应商：内置 Ollama
- Base URL：`http://localhost:11434/v1`
- 模型：`qwen2.5:7b`

### 使用外接 OpenAI 兼容接口

- 供应商：外接 OpenAI 兼容
- Base URL：服务商地址，例如 `https://api.deepseek.com/v1`
- API Key：你的密钥
- 模型：服务商模型名

## Docker

```bash
cp .env.example .env
docker compose up --build
```

默认把数据写入 `chatnext-data` 卷，把 `./workspace` 挂载为 `file.read` 的工作目录。

## 配置

| 环境变量 | 默认值 | 说明 |
|---|---|---|
| `CHATNEXT_TOKEN` | `dev-token` | 所有 `/api/**` 请求的固定令牌 |
| `CHATNEXT_DB_PATH` | `./data/chatnext.db` | SQLite 文件 |
| `CHATNEXT_SETTINGS_PATH` | `./data/llm-settings.json` | LLM 配置（明文） |
| `CHATNEXT_WORK_DIR` | `./workspace` | `file.read` 的沙箱根目录 |
| `CHATNEXT_LLM_BASE_URL` | `http://localhost:11434/v1` | 首次启动的默认 LLM 地址 |
| `CHATNEXT_LLM_MODEL` | `qwen2.5:7b` | 首次启动的默认模型 |
| `CHATNEXT_LLM_API_KEY` | 空 | 首次启动的默认密钥 |
| `CHATNEXT_TOKEN_BUDGET` | `8000` | 单轮上下文 token 预算，超出后截断最旧历史 |
| `CHATNEXT_MCP_ENABLED` | `true` | 是否启用 MCP 客户端 |
| `CHATNEXT_FILE_MAX_BYTES` | `1048576` | 文件工具单文件读写上限 |
| `CHATNEXT_SHELL_ENABLED` | `false` | 是否注册 shell 工具（仍需命令白名单） |

`CHATNEXT_LLM_*` 只在配置文件不存在时生效；之后以界面保存的配置为准。

## API

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/chat/health` | 健康检查，返回 jar 实际版本 |
| GET | `/api/chat/stream` | SSE 对话流（短消息 / EventSource） |
| POST | `/api/chat/stream` | SSE 对话流（长消息 / fetch 流式读取） |
| POST | `/api/chat/stop` | 停止当前会话的生成 |
| POST | `/api/chat/conversations` | 新建会话 |
| GET | `/api/chat/conversations` | 会话列表 |
| GET | `/api/chat/conversations/{id}/messages` | 历史消息 |
| GET | `/api/chat/conversations/{id}/events` | 任务/工具事件（用于恢复任务面板） |
| GET | `/api/chat/agents` | 智能体列表 |
| GET | `/api/chat/tools` | 工具列表（含 MCP） |
| GET | `/api/chat/mcp/status` | MCP Server 连接状态 |
| GET | `/api/chat/models` | 当前模型 |
| GET/POST | `/api/chat/llm/providers` | 供应商列表 / 新增 |
| PUT/DELETE | `/api/chat/llm/providers/{id}` | 更新 / 删除供应商 |
| GET/POST | `/api/chat/llm/models` | 模型列表 / 新增 |
| PUT/DELETE | `/api/chat/llm/models/{id}` | 更新 / 删除模型 |
| POST | `/api/chat/llm/models/{id}/test` | 模型连通性测试 |
| GET | `/api/chat/llm/agents` | 智能体模型绑定 |
| PUT | `/api/chat/llm/agents/{agentId}` | 绑定智能体默认模型 |
| GET/PUT | `/api/chat/settings/llm` | 读取/保存 LLM 配置（兼容旧接口） |
| POST | `/api/chat/settings/llm/test` | 连通性测试 |
| POST | `/api/chat/confirm` | 人工确认占位 |

会话生命周期、附件与 MCP 相关接口见下方对应章节。

SSE 事件见 [contracts/events.contract.json](contracts/events.contract.json) 与 [docs/SSE.md](docs/SSE.md)。

`/api/studio/chat/**` 是完整前端的兼容层：`stream`、`conversations`、`models`、`a2a/agents` 使用真实数据；BPM、知识库、附件、协作等返回 mock 空数据。

## Maven 坐标

```xml
<dependency>
    <groupId>net.ooder</groupId>
    <artifactId>chatnext</artifactId>
    <version>5.0.2</version>
</dependency>
```

## 测试

```bash
# 单元与契约测试（版本一致性、SSE 契约、沙箱越权）
mvn test

# 完整构建（跳过 GPG 签名，适合本地/CI 主分支）
mvn -Dgpg.skip=true verify

# 前端端到端（Playwright + 内置 mock LLM，需 Node 18+）
cd e2e && npm ci && npx playwright test
```

e2e 说明见 [e2e/README.md](e2e/README.md)。

发布状态与操作见 [docs/PUBLISHING.md](docs/PUBLISHING.md)。

## 版本矩阵

| chatnext | llm-sdk | agent-sdk-mcp | context-spi | JDK |
|---|---|---|---|---|
| 5.0.x | 5.0.1 | — | 5.0.1 | 25 |
| 5.1.x | 5.1.0 | 5.1.0 | 5.0.1 | 25 |

## 文档

- [Quickstart](docs/QUICKSTART.md)
- [架构](docs/ARCHITECTURE.md)
- [工具参考](docs/TOOLS.md)
- [SSE 事件契约](docs/SSE.md)
- [MCP 客户端](docs/MCP.md)
- [贡献指南](CONTRIBUTING.md)
- [行为准则](CODE_OF_CONDUCT.md)
- [安全策略](SECURITY.md)
- [发布说明 5.0.0](docs/RELEASE-5.0.0.md)
- [5.1 路线图](docs/ROADMAP-5.1.md) 与 [Issue 清单](docs/BACKLOG-5.1.md)
- [Maven Central 发布指南](docs/PUBLISHING.md)

## 会话

- `PUT /api/chat/conversations/{id}/title` 重命名
- `DELETE /api/chat/conversations/{id}` 软删除；`GET /api/chat/conversations/trash` 回收站
- `POST /api/chat/conversations/{id}/restore` 恢复；`DELETE /api/chat/conversations/{id}/purge` 彻底删除（级联附件）
- `GET /api/chat/conversations/search?q=` 标题与消息全文搜索
- `GET /api/chat/conversations/{id}/export` 导出 Markdown
- `GET /api/chat/conversations/{id}/events/page?page=&size=` 任务事件分页
- `GET/PUT /api/chat/conversations/{id}/model` 读取/切换会话模型

## 多模型

- 供应商与模型存在 SQLite（`llm_provider` / `llm_model`），旧 `llm-settings.json` 首次启动自动迁移为 `default`
- 解析顺序：显式模型 → 会话绑定 → 智能体绑定 → SDK 选路 → `default` → 首个启用模型 → 旧单配置
- 主模型无产出即失败时自动降级到 `fallbackModel`，并通过 `progress` 事件提示
- 单轮 token 预算由 `CHATNEXT_TOKEN_BUDGET` 控制，超出时截断最旧历史

## 附件

- `POST /api/chat/attachments`（multipart：`file` + 可选 `conversationId`）上传并解析
- `GET /api/chat/attachments?conversationId=` 列表；`DELETE /api/chat/attachments/{id}` 删除
- 兼容完整前端：`POST /api/attachment/upload-batch`（`files[]`，返回 `rawText` / `charCount`）
- 支持 `txt` / `md` / `pdf`，单文件 ≤10 MiB，正文存 SQLite
- 发消息时用 `attachmentIds`；完整前端通过 `contextAttachments` 传入，二者都会拼入模型上下文

## 工具安全

- `http.fetch` 只允许 http/https，拒绝回环、私网、链路本地地址，不跟随重定向。
- `http.post` 还需命中 `chatnext.tools.http.allowed-hosts` 白名单；未配置时默认拒绝。
- `file.read` / `file.list` / `file.write` / `file.patch` 只能访问 `CHATNEXT_WORK_DIR`，拒绝路径穿越与符号链接逃逸；写入受 `CHATNEXT_FILE_MAX_BYTES` 限制。
- `json.query` 纯本地计算，不访问网络。
- `shell` 默认不注册；设置 `CHATNEXT_SHELL_ENABLED=true` 后仍需在 `chatnext.tools.shell.allowed-commands` 中显式放行命令。
- `time.now` 无参数。

完整参数、返回值与错误约定见 [docs/TOOLS.md](docs/TOOLS.md)。

## MCP 工具

5.1 起支持接入外部 MCP Server，工具统一以 `mcp_<server>_<tool>` 注册：

- stdio：必须命中 `chatnext.mcp.allowed-commands` 白名单，否则拒绝启动
- http：支持 JSON 响应与响应内 SSE
- 状态查询：`GET /api/chat/mcp/status`

详见 [docs/MCP.md](docs/MCP.md)。

## 安全说明

- 固定令牌只适用于本地单用户 MVP，不是多用户鉴权方案。
- 令牌支持 `X-ChatNext-Token`、`Authorization: Bearer`、`?token=`，以及完整前端的 `access_token` Cookie/查询参数。
- LLM apiKey 按产品决策以明文保存在本地配置文件，请限制文件权限。
- 不要把服务直接暴露到公网。

## 许可

MIT，详见 [LICENSE](LICENSE)。
