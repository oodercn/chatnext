# Changelog

## [5.0.1] - 2026-11-29

### Changed

- LLM 客户端切换为 5.0 基线 `net.ooder:llm-sdk:5.0.0` 的 `OpenAiCompatibleDriver`。
- 会话地址归一化使用 5.0 基线 `net.ooder:context-spi:5.0.0` 的 `ContextAddress`。
- 排除 `llm-sdk` 从父 POM 继承的 `ooder-workflow`，避免引入 `iot-webclient` Web 链路。
- 关闭平台 `UnifiedLlmAutoConfiguration`，chatnext 只保留自己的 LLM 配置。

## [5.0.0] - 2026-11-29

### Added

- 完整 chatnext 前端工作台作为默认入口（`/`），保留精简页 `/lite.html`。
- `/api/studio/chat/**` 最小兼容后端：会话、消息、模型、智能体与 SSE 走真实数据，其余业务面板 mock。
- 独立对话工作台 UI：会话列表、流式对话、任务面板、工具面板。
- 固定令牌鉴权，单用户本地运行。
- SQLite 持久化：会话、消息、事件。
- 内置 Ollama 与外接 OpenAI 兼容接口，独立 LLM 配置界面与连通性测试。
- 三个工具：`time.now`、`http.fetch`、`file.read`。
- `@` 智能体选择、停止生成、任务面板从事件表恢复。
- 长消息通过 `POST /api/chat/stream` 发送，短消息走 EventSource。
- SSE 契约 `contracts/events.contract.json` 与契约测试。
- Dockerfile、docker-compose、Quickstart。

### Security

- `http.fetch` 拒绝回环/私网/链路本地地址，不跟随重定向。
- `file.read` 限制在工作目录内，拒绝路径穿越与符号链接逃逸。

### Notes

- RBAC 与审计不在 MVP；按计划在 M4 以 MIT 开源。
