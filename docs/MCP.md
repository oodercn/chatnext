# MCP 客户端

chatnext 5.1 起内置 MCP（Model Context Protocol）客户端，可直接把外部 MCP Server 的工具接入对话。

实现位置：`agent-sdk/agent-sdk-mcp`（坐标 `net.ooder:agent-sdk-mcp:5.1.0-SNAPSHOT`）。协议、传输与工具发现都在 SDK；chatnext 只负责 Spring 配置装配、工具适配与状态接口。

## 配置

在 `application.yml` 或启动参数中声明：

```yaml
chatnext:
  mcp:
    enabled: true
    # stdio 允许执行的命令白名单；默认空表示禁止启动任何本地进程
    allowed-commands: [npx, node, uvx, python]
    servers:
      - name: everything
        transport: stdio
        command: [npx, "-y", "@modelcontextprotocol/server-everything"]
        timeout-ms: 30000
      - name: deepwiki
        transport: http
        url: https://mcp.deepwiki.com/mcp
        timeout-ms: 30000
        headers:
          User-Agent: chatnext/5.1
```

也可用命令行覆盖：

```bash
mvn spring-boot:run -Dspring-boot.run.arguments="--chatnext.mcp.allowed-commands=npx,node"
```

## 工具命名

外部工具会加前缀注册，避免与内置工具冲突：

```text
mcp_<server>_<tool>
```

例如 `deepwiki` 服务的 `read_wiki_structure` 注册为 `mcp_deepwiki_read_wiki_structure`。
名称中的非字母数字字符会替换为 `_`，超过 64 字符时截断并追加短哈希。

## 状态查询

```bash
curl -H "X-ChatNext-Token: dev-token" http://localhost:8080/api/chat/mcp/status
```

返回每个服务的状态：

```json
{
  "enabled": true,
  "servers": [
    {"name": "deepwiki", "transport": "http", "state": "READY", "tools": 3,
     "toolNames": ["mcp_deepwiki_read_wiki_structure", "..."],
     "endpoint": "http:https://mcp.deepwiki.com/mcp"}
  ]
}
```

`state` 取值：`STARTING`、`READY`、`ERROR`。单个服务失败不影响应用启动。

## 安全边界

- stdio 必须命中 `allowed-commands` 白名单，否则拒绝启动，并在状态里返回 `ERROR`。
- MCP 工具与内置工具走同一套执行与事件链路（`tool_call` / `step`），调用结果写入 SQLite。
- http 仅支持 `http/https`；请求头可配置，但不会记录到日志。
- 服务端反向请求（`sampling/createMessage`、`roots/list`）暂不支持，会返回 `-32601`。

## 已知限制

- 不支持服务端主动推送的独立 GET SSE 通道；仅处理 POST 响应内的 JSON 或 SSE。
- 不做工具级人工确认；写操作由 MCP Server 自身的权限模型约束。
- 连接在启动时建立，暂不支持运行期热加载（重启生效）。
