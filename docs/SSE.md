# chatnext SSE 契约

端点：`GET /api/chat/stream?conversationId=&message=&agentId=&token=`

长消息可用 `POST /api/chat/stream`，请求体：

```json
{"conversationId":"...","message":"...","agentId":"general"}
```

停止生成：`POST /api/chat/stop`，请求体 `{"conversationId":"..."}`。服务端会在下一个 token/工具边界停止，并返回 `complete` 事件，`data.stopped=true`。

- `Content-Type: text/event-stream`
- 每个事件形如：

```
event: token
data: {"text":"你好"}

```

## 事件

| 事件 | data | 说明 |
|---|---|---|
| `connected` | `{conversationId, userMessageId, modelId, model}` | 流建立，会话与模型已确定；`modelId` 为空表示跟随默认 |
| `thinking` | `{text}` | 模型推理增量（若有） |
| `step` | `{id, title, status}` | 任务步骤，status=`running/done` |
| `tool_call` | `{id, name, arguments, status, result?}` | 工具调用与结果 |
| `token` | `{text}` | 正文增量 |
| `progress` | `{text}` | 进度提示（请求模型 / 生成回答） |
| `complete` | `{conversationId, messageId, content}` | 本轮完成 |
| `error` | `{message}` | 错误，流随后关闭 |

## 顺序保证

1. `connected` 必为首个事件。
2. `tool_call(running)` 一定先于同 id 的 `tool_call(done|error)`。
3. `complete` 或 `error` 之后流关闭，不会再有事件。

## 兼容

契约只增不改。新增事件必须同时更新：

- `contracts/events.contract.json`
- 服务端 `ChatService`
- 前端 `app.js`
- 本文档
