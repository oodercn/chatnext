# chatnext 端到端测试

Playwright 用例覆盖主路径：新建会话、发消息与工具调用、停止生成、切换模型、附件上传、刷新恢复、模型管理页。

测试自带 OpenAI 兼容的 mock LLM（`mock-llm.js`），第一轮返回 `time.now` 工具调用，第二轮流式返回固定文本，因此无需真实模型或 Ollama。

## 运行

要求：Node 18+、JDK 25、已构建 jar（`mvn -DskipTests package`）。

```bash
cd e2e
npm ci
npx playwright test
```

- 默认使用本机 Chrome（`channel: chrome`）。没有 Chrome 时先执行 `npx playwright install chromium`，再设置 `PLAYWRIGHT_CHANNEL=` 使用内置浏览器。
- `webServer` 会自动启动 mock LLM（19090）与 chatnext（18081）。若端口已被占用且非 CI 环境，会复用已有服务。
- 报告：`e2e/report`（HTML）；失败截图与 trace：`e2e/test-results`。

## 环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `CHATNEXT_BASE_URL` | `http://127.0.0.1:18081` | 被测服务地址 |
| `MOCK_LLM_URL` | `http://127.0.0.1:19090` | mock LLM 地址 |
| `PLAYWRIGHT_CHANNEL` | `chrome` | 浏览器通道；设为空使用内置 Chromium |

## CI

`.github/workflows/ci.yml` 的 `e2e` job 会构建 jar、安装 Chromium 并运行全部用例，报告与失败截图作为产物上传。
