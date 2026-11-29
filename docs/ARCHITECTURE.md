# chatnext 架构（5.1）

## 目标

用最小依赖跑通「对话 → 思考 → 工具调用 → 结果 → 持久化」闭环，并把通用能力（MCP、多模型路由）下沉到 SDK。

## 组件

```
浏览器（静态 UI）
   │  SSE /api/chat/stream
   ▼
chatnext-server (Spring Boot 3.5.3 / JDK 25)
   ├─ TokenFilter          固定令牌鉴权
   ├─ ChatController       会话、消息、事件、智能体、工具、流（GET/POST）、健康检查
   ├─ LlmModelController   供应商/模型 CRUD、智能体绑定、连通性测试
   ├─ AttachmentController 附件上传/列表/删除
   ├─ McpController        MCP Server 状态
   ├─ ChatService          单轮对话编排、工具循环、停止、降级
   ├─ LlmModelService      模型解析（显式→会话→智能体→SDK→default）、降级
   ├─ ContextBudgeter      单轮 token 预算与历史截断
   ├─ AttachmentService    文本/PDF 解析、上下文拼接
   ├─ StreamRegistry       会话级停止标记
   ├─ ToolRegistry         内置工具 + MCP 工具统一注册
   ├─ McpServerManager     MCP 生命周期、工具发现与适配
   ├─ ToolSandbox          工作目录沙箱（防穿越/符号链接逃逸）
   ├─ HostGuard            出站域名白名单与私网拦截
   ├─ SqliteStore          conversation / message / event / attachment
   └─ LlmConfigStore       llm_provider / llm_model / llm_agent_binding
```

依赖：

- `net.ooder:llm-sdk`：`LlmPoolManagerImpl`、`LlmRouterImpl`、`MultiLlmAdapterApiImpl`
- `net.ooder:agent-sdk-mcp`：stdio / HTTP 传输、JSON-RPC 客户端、工具发现

## 一次请求

1. 浏览器创建会话（或复用当前会话）。
2. `EventSource` 打开 `/api/chat/stream`，带 `conversationId`、`message`、`agentId`、`token`。
3. 服务端解析模型：显式 → 会话绑定 → 智能体绑定 → SDK 选路 → `default` → 首个启用模型。
4. 保存用户消息，读取历史，拼系统提示词；`ContextBudgeter` 按 token 预算截断最旧历史。
5. 若带附件（`attachmentIds` 或 `contextAttachments`），把解析文本注入本次发送给模型的最后一条 user 消息（数据库仍存原文）。
6. 调用 LLM 流式接口：
   - 正文增量 → `token`；推理增量 → `thinking`
   - 工具调用 → `tool_call` + `step`；工具结果回填 `role=tool`，最多 3 轮
7. 主模型无 token 产出即失败时，调用 SDK `fallbackModel` 切换，发 `progress` 后重试。
8. 最终内容保存为 assistant 消息，发送 `complete`。
9. 停止请求写入 `StreamRegistry`，服务端在下个 token/工具边界中断并返回 `stopped=true`。
10. 工具事件写入 `event` 表；前端切回会话时通过 `GET /conversations/{id}/events` 恢复任务面板。

## 数据模型

| 表 | 字段 |
|---|---|
| `conversation` | id, title, model_id, deleted_at, created_at, updated_at |
| `message` | id, conversation_id, role, content, created_at |
| `event` | id, conversation_id, type, data, created_at |
| `attachment` | id, conversation_id, name, content_type, size, text, created_at |
| `llm_provider` | id, name, type, base_url, api_key, enabled |
| `llm_model` | id, provider_id, name, display_name, temperature, max_tokens, enabled |
| `llm_agent_binding` | agent_id, model_id |

软删除通过 `conversation.deleted_at` 实现；彻底删除级联清理消息、事件与附件。

## 工具

| 工具 | 约束 |
|---|---|
| `time.now` | 无参数 |
| `http.fetch` | http/https；拒绝回环/私网/链路本地/元数据地址；不跟随重定向；响应截断 |
| `http.post` | 额外要求命中 `allowed-hosts` 白名单；请求体上限 256 KiB |
| `file.read` / `file.list` | 仅 `CHATNEXT_WORK_DIR`；拒绝穿越与符号链接逃逸 |
| `file.write` / `file.patch` | 同上，写入受 `CHATNEXT_FILE_MAX_BYTES` 限制；补丁原子替换 |
| `json.query` | 纯本地计算 |
| `shell` | 默认不注册；开启后仍需命令白名单 |
| `mcp_<server>_<tool>` | 由 MCP Server 提供；stdio 命令需命中白名单 |

参数与错误约定见 [TOOLS.md](TOOLS.md)。

## 安全边界

- 固定令牌只用于本地单用户，不是多用户鉴权。
- 文件工具统一走 `ToolSandbox`；出站 HTTP 统一走 `HostGuard`。
- MCP stdio 只允许启动白名单可执行文件；未配置白名单时拒绝。
- LLM apiKey 明文落盘，属于产品决策；部署时必须限制文件权限。
- 服务默认不做公网暴露，生产化（RBAC/审计）在 M4 以 MIT 开源。
