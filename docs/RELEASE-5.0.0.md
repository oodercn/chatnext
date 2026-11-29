# chatnext 5.0.0 发布说明

发布日期：2026-11-29
许可：MIT
仓库：`https://github.com/oodercn/chatnext` · `https://gitee.com/ooderCN/chatnext`

## 一、这是什么

chatnext 是一个单机可跑的对话工作台：流式回答、工具调用、任务时间线、LLM 配置都在一个页面里完成。5.0.0 是首个开源版本，目标是让开发者用一条命令跑起来，而不是先搭一套平台。

## 二、Maven 坐标

```xml
<dependency>
    <groupId>net.ooder</groupId>
    <artifactId>chatnext</artifactId>
    <version>5.0.0</version>
</dependency>
```

发布地址：

```text
https://repo1.maven.org/maven2/net/ooder/chatnext/5.0.0/
```

## 三、版本内容

### 完整前端

- 默认入口 `/`：完整 chatnext 工作台
- 会话侧栏、消息流、任务时间线、`@` 智能体、模型选择、LLM 设置
- 精简入口 `/lite.html`
- `?token=` 自动完成浏览器令牌引导

### 后端最小支撑

- 固定令牌鉴权：`X-ChatNext-Token`、`Authorization: Bearer`、`?token=`、`access_token` Cookie
- SQLite 持久化：会话、消息、任务事件（WAL）
- SSE 对话流：`connected / token / thinking / progress / step / tool_call / complete / error`
- 停止生成、任务面板恢复、长消息 POST 流
- 内置 Ollama 与外接 OpenAI 兼容接口，独立配置界面与连通性测试
- `/api/studio/chat/**` 兼容层：会话、消息、模型、智能体走真实数据，业务面板 mock

### 三个工具

| 工具 | 说明 | 安全边界 |
|---|---|---|
| `time.now` | 当前时间 | 无参数 |
| `http.fetch` | 抓取网页 | 仅 http/https，拒绝回环/私网/链路本地，不跟随重定向 |
| `file.read` | 读取文件 | 限制在工作目录，拒绝路径穿越与符号链接逃逸 |

## 四、快速开始

```bash
export CHATNEXT_TOKEN=dev-token
mvn spring-boot:run
```

浏览器打开：

```text
http://localhost:8080/?token=dev-token
```

Ollama：

```bash
ollama serve
ollama pull qwen2.5:7b
```

在「LLM 设置」中选择内置 Ollama，Base URL `http://localhost:11434/v1`，模型 `qwen2.5:7b`。

Docker：

```bash
cp .env.example .env
docker compose up --build
```

## 五、验证情况

- 单元测试 8/8 通过
- 真实 Ollama `qwen2.5:0.5b` 验证普通对话、工具调用、消息落库
- 浏览器验证完整界面：欢迎区、发送消息、助手回复、任务步骤、历史会话

## 六、已知限制

- 单用户固定令牌，不是多用户鉴权方案
- LLM apiKey 按产品决策明文保存在本地配置文件
- BPM、知识库、附件、协作面板为 mock，未接入真实实现
- Docker 构建未在本机验证（开发机未安装 Docker）

## 七、后续路线

| 里程碑 | 内容 |
|---|---|
| M2 | 工具扩展与工具市场 |
| M3 | 多模型路由与上下文预算 |
| M4 | RBAC 与审计（MIT 开源） |
| M5 | 集群与多租户 |
