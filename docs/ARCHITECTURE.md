# chatnext 架构（MVP）

## 目标

用最小依赖跑通「对话 → 思考 → 工具调用 → 结果 → 持久化」闭环。

## 组件

```
浏览器（静态 UI）
   │  SSE /api/chat/stream
   ▼
chatnext-server (Spring Boot 3.5.3 / JDK 25)
   ├─ TokenFilter          固定令牌鉴权
   ├─ ChatController       会话、消息、事件、智能体、工具、流（GET/POST）
   ├─ SettingsController   LLM 配置与连通性测试
   ├─ ChatService          单轮对话编排、工具循环、停止
   ├─ StreamRegistry       会话级停止标记
   ├─ LlmClient            OpenAI 兼容流式客户端
   ├─ ToolRegistry         time.now / http.fetch / file.read
   ├─ SqliteStore          conversation / message / event
   └─ LlmSettingsStore     llm-settings.json（明文）
```

## 一次请求

1. 浏览器创建会话（或复用当前会话）。
2. `EventSource` 打开 `/api/chat/stream`，带 `conversationId`、`message`、`agentId`、`token`。
3. 服务端保存用户消息，读取最近历史，拼系统提示词。
4. 调用 LLM 流式接口：
   - 正文增量 → `token`
   - 推理增量 → `thinking`
   - 工具调用 → `tool_call` + `step`
5. 工具执行结果作为 `role=tool` 消息回填，进入下一轮，最多 3 轮。
6. 最终内容保存为 assistant 消息，发送 `complete`。
7. 停止请求写入 `StreamRegistry`，服务端在下个 token/工具边界中断并返回 `stopped=true`。
8. 工具事件写入 `event` 表；前端切换会话时通过 `GET /conversations/{id}/events` 恢复任务面板。

## 数据模型

| 表 | 字段 |
|---|---|
| `conversation` | id, title, created_at, updated_at |
| `message` | id, conversation_id, role, content, created_at |
| `event` | id, conversation_id, type, data, created_at |

## 工具

| 工具 | 约束 |
|---|---|
| `time.now` | 无参数 |
| `http.fetch` | http/https；拒绝回环/私网/链路本地；不跟随重定向；响应截断 |
| `file.read` | 仅 `CHATNEXT_WORK_DIR`；拒绝路径穿越与符号链接逃逸；UTF-8 文本 |

## 安全边界

- 固定令牌只用于本地单用户，不是多用户鉴权。
- LLM apiKey 明文落盘，属于产品决策；部署时必须限制文件权限。
- 服务默认不做公网暴露，生产化（RBAC/审计）在 M4 以 MIT 开源。
