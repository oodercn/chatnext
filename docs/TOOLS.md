# 工具参考

chatnext 5.1 默认注册 8 个内置工具，另有一个默认关闭的 `shell`。所有文件类工具都通过 `ToolSandbox` 解析路径，只能访问 `CHATNEXT_WORK_DIR`（默认 `./workspace`）。

## 总览

| 工具 | 作用 | 网络 | 写操作 |
|---|---|---|---|
| [`time.now`](#timenow) | 返回当前时间 | 否 | 否 |
| [`http.fetch`](#httpfetch) | 抓取公网页面 | 是 | 否 |
| [`http.post`](#httppost) | POST 到白名单域名 | 是 | 否 |
| [`file.read`](#fileread) | 读取文本文件 | 否 | 否 |
| [`file.list`](#filelist) | 列目录 | 否 | 否 |
| [`file.write`](#filewrite) | 覆盖写文件 | 否 | 是 |
| [`file.patch`](#filepatch) | 按行区间替换 | 否 | 是 |
| [`json.query`](#jsonquery) | 本地 JSON 取值 | 否 | 否 |
| [`shell`](#shell默认关闭) | 受限命令执行 | 视命令 | 视命令 |

工具列表：`GET /api/chat/tools`。MCP 工具以 `mcp_<server>_<tool>` 前缀注册，见 [MCP.md](MCP.md)。

## time.now

无参数，返回：

```json
{"iso":"2026-11-30T10:00:00+08:00","epochMillis":1796000000000}
```

## http.fetch

| 参数 | 必填 | 说明 |
|---|---|---|
| `url` | 是 | 仅 `http` / `https` |
| `maxChars` | 否 | 返回字符上限，默认 8000，最大 20000 |

约束：

- 拒绝回环、私网、链路本地（含 `169.254.169.254`）、组播地址与 `.local` / `.internal` 域名
- 不跟随重定向（`followRedirects = NEVER`）
- 响应体截断到 256 KiB，二进制内容只返回长度

## http.post

| 参数 | 必填 | 说明 |
|---|---|---|
| `url` | 是 | 必须命中 `chatnext.tools.http.allowed-hosts` |
| `body` | 是 | 请求体，上限 256 KiB |
| `contentType` | 否 | 默认 `application/json` |
| `maxChars` | 否 | 返回字符上限，默认 8000 |

约束：白名单按精确或后缀匹配（`example.com` 放行 `api.example.com`，不放行 `evil-example.com`）；白名单与私网校验同时生效；不跟随重定向；超时 20 s。

未配置 `chatnext.tools.http.allowed-hosts` 时直接拒绝。

## file.read

| 参数 | 必填 | 说明 |
|---|---|---|
| `path` | 是 | 相对工作目录的路径 |
| `maxBytes` | 否 | 读取上限，默认 64 KiB，最大 512 KiB |

拒绝 `../`、绝对路径、指向工作目录之外的符号链接；含 NUL 字节按二进制拒绝。

## file.list

| 参数 | 必填 | 说明 |
|---|---|---|
| `path` | 否 | 目录，默认 `.` |
| `maxEntries` | 否 | 条目上限，默认 200，最大 1000 |

返回 JSON 数组，含名称、类型、大小。

## file.write

| 参数 | 必填 | 说明 |
|---|---|---|
| `path` | 是 | 相对工作目录的路径 |
| `content` | 是 | UTF-8 文本 |
| `overwrite` | 否 | 默认 `true`；为 `false` 时目标已存在则拒绝 |

约束：父目录必须已存在且位于工作目录内；内容超过 `CHATNEXT_FILE_MAX_BYTES`（默认 1 MiB）拒绝；拒绝绝对路径与符号链接逃逸。

## file.patch

| 参数 | 必填 | 说明 |
|---|---|---|
| `path` | 是 | 目标文件 |
| `startLine` | 是 | 1 起始的起始行（含） |
| `endLine` | 否 | 结束行（含），默认等于 `startLine` |
| `content` | 否 | 替换内容，空串表示删除该区间 |

实现为「临时文件 + 原子替换」，范围或大小校验失败时不落盘。

## json.query

| 参数 | 必填 | 说明 |
|---|---|---|
| `json` | 是 | JSON 文本，上限 256 KiB |
| `path` | 否 | `a.b[0].c` 形式；为空返回整个文档 |

纯本地计算，不访问网络；路径不存在时返回 `IllegalArgumentException`。

## shell（默认关闭）

| 参数 | 必填 | 说明 |
|---|---|---|
| `command` | 是 | 字符串数组，如 `["cmd","/c","dir"]` |
| `cwd` | 否 | 工作目录，默认 `.` |
| `timeoutSeconds` | 否 | 默认 10 s |

启用方式：

```yaml
chatnext:
  tools:
    shell:
      enabled: true
      allowed-commands: [cmd, git]
```

或环境变量 `CHATNEXT_SHELL_ENABLED=true`。未配置白名单时不注册该工具；执行时仍校验命令首项白名单、工作目录沙箱与输出上限（64 KiB）。

## 错误约定

- 参数或越权错误统一抛 `IllegalArgumentException`
- 对话中通过 `tool_call` 事件上报，`status=error`，随后继续对话
- HTTP API 直调场景由 `ApiExceptionHandler` 转为 400

## 测试

- `ToolExpansionTest`：8 个内置工具的功能用例
- `ToolSafetyTest`：路径穿越、绝对路径、符号链接逃逸、私网/元数据地址、白名单伪装、大小上限、禁止重定向
- `McpServerManagerTest`：MCP stdio 命令白名单
