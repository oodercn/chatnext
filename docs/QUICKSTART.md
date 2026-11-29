# chatnext Quickstart

目标：从 clone 到第一条消息，不依赖任何内部服务或账号。

## 1. 准备

- JDK 25
- Maven 3.9+
- 可选：Ollama（本地模型）或任意 OpenAI 兼容服务

## 2. 启动

```bash
export CHATNEXT_TOKEN=dev-token
mvn spring-boot:run
```

打开 <http://localhost:8080>，输入令牌 `dev-token`。

本地调试也可直接打开 <http://localhost:8080/?token=dev-token>，页面会把令牌写入浏览器本地存储后从地址栏移除。仅限本机使用。

## 3. 配置模型

### 方式 A：Ollama

```bash
ollama serve
ollama pull qwen2.5:7b
```

在「LLM 设置」中填写：

| 字段 | 值 |
|---|---|
| 供应商 | 内置 Ollama |
| Base URL | `http://localhost:11434/v1` |
| 模型 | `qwen2.5:7b` |

点击「测试连接」，看到「连接成功」后保存。

### 方式 B：外接 OpenAI 兼容

| 字段 | 值 |
|---|---|
| 供应商 | 外接 OpenAI 兼容 |
| Base URL | 例如 `https://api.deepseek.com/v1` |
| API Key | 你的密钥 |
| 模型 | 服务商模型名 |

## 4. 验证

依次尝试：

1. 输入「现在几点了？请调用工具获取当前时间。」→ 右侧出现 `time.now` 工具卡。
2. 在 `workspace/` 放一个 `README.md`，输入「读取 README.md 并总结」→ 出现 `file.read`。
3. 输入「抓取 https://example.com 并告诉我标题」→ 出现 `http.fetch`。

## 5. 数据位置

| 数据 | 默认路径 |
|---|---|
| SQLite | `./data/chatnext.db` |
| LLM 配置 | `./data/llm-settings.json`（明文） |
| 文件沙箱 | `./workspace` |

## 6. 常见问题

**401 invalid token**：检查 `CHATNEXT_TOKEN` 与页面输入是否一致。

**测试连接失败**：确认 Base URL 可从服务端访问；Ollama 默认端口 11434。

**模型不调用工具**：确认模型支持 tool calling；不支持时仍可普通对话。

**file.read 拒绝路径**：路径必须位于 `CHATNEXT_WORK_DIR` 内，且不能通过符号链接逃逸。

## 7. Docker

```bash
cp .env.example .env
docker compose up --build
```

默认数据在 `chatnext-data` 卷，`./workspace` 为文件沙箱。
