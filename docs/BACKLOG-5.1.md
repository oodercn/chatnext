# chatnext 5.1 Issue 清单

- 里程碑：`5.1.0`
- 来源：[ROADMAP-5.1.md](ROADMAP-5.1.md)
- 标签约定：`area/core`、`area/eng`、`area/test`、`prio/p0`、`scope/5.1`
- 状态：待录入（本地清单，尚未在 Gitee/GitHub 创建）

## 录入说明

本机未配置 Gitee/GitHub 令牌，因此先落成本地清单。配置令牌后可按下面命令批量创建：

```bash
# GitHub（需 gh auth login，body 取自本文对应小节）
gh issue create --title "CORE-01 MCP 客户端" --body "见 docs/BACKLOG-5.1.md#core-01-mcp-客户端" \
  --label "area/core,prio/p0,scope/5.1" --milestone 5.1.0

# Gitee（需 access_token）
curl -X POST "https://gitee.com/api/v5/repos/ooderCN/chatnext/issues" \
  -d "access_token=$GITEE_TOKEN" -d "repo=chatnext" \
  -d "title=CORE-01 MCP 客户端" -d "body=见 docs/BACKLOG-5.1.md"
```

## 依赖与顺序

| 批次 | Issue | 说明 |
|---|---|---|
| 1 | ENG-01、ENG-02、TEST-01 | 先建立版本基线、CI 与契约测试，后续改动才可验证 |
| 2 | CORE-01、CORE-03 | MCP 接入与多模型，互不依赖，可并行 |
| 3 | CORE-02、CORE-04 | 工具扩展依赖 CORE-01 的统一注册表；附件独立 |
| 4 | CORE-05、TEST-02、TEST-03 | 会话生命周期与测试补齐 |
| 5 | ENG-03、ENG-04 | Docker 实机、文档六件套，收口发版 |

---

## CORE-01 MCP 客户端

**标签**：`area/core` `prio/p0` `scope/5.1` · **状态：已实现（待发版）**

**背景**：当前只有 3 个内置工具，外部能力必须改代码。MCP 是事实标准，接入一次即可复用整个生态。

**交付**

- [x] 实现 stdio 与 HTTP/SSE 两种传输，代码位于 `agent-sdk/agent-sdk-mcp`（`net.ooder:agent-sdk-mcp:5.1.0-SNAPSHOT`），chatnext 仅做配置装配
- [x] 工具发现：读取 `tools/list`，把 JSON Schema 映射为现有 `Tool` 契约
- [x] 调用：`tools/call` 结果转为 `tool_call` 事件，支持超时与取消
- [x] 配置：`chatnext.mcp.servers[]`（name、transport、command/url、env、headers、timeout）
- [x] 白名单：仅允许配置中声明的 Server；stdio 命令必须命中 `chatnext.mcp.allowed-commands`
- [x] 与内置工具统一进 `ToolRegistry`，MCP 工具统一前缀 `mcp_<server>_<tool>`

**验收**

- [x] 接入 2 个公开 MCP Server：`mcp.deepwiki.com`（3 工具）、`gitmcp.io/docs`（5 工具），状态均为 READY
- [x] 真实调用：`mcp_deepwiki_read_wiki_structure` 查询 `facebook/react` 成功返回页面结构
- [x] 未在白名单的 Server 启动时被拒绝（`McpServerManagerTest`）
- [x] 单次调用超时/错误返回 `tool_call(error)`，不阻塞后续对话

**证据**

- 状态：`GET /api/chat/mcp/status` → 两个 server `state=READY`
- 测试：`McpToolAdapterTest`、`HttpMcpTransportTest`、`McpServerManagerTest`（含 stdio 伪服务端到端）
- 文档：[MCP.md](MCP.md)

**遗留**：服务端反向请求（sampling/roots）未实现；运行期热加载未实现。

---

## CORE-02 工具扩展 3→8

**标签**：`area/core` `prio/p0` `scope/5.1` · **状态：已完成**

**背景**：只有只读工具，任务无法真正落地。

**交付**

- [x] `file.list`：列目录，限制 `CHATNEXT_WORK_DIR`
- [x] `file.write`：覆盖写，限制工作目录，单文件大小上限（默认 1 MiB）
- [x] `file.patch`：按行区间替换，临时文件 + 原子替换，失败不落盘
- [x] `http.post`：域名白名单（`chatnext.tools.http.allowed-hosts`）、请求体上限、20s 超时
- [x] `json.query`：支持 `a.b[0].c` 路径，纯本地计算
- [x] `shell`：`@ConditionalOnProperty`，`chatnext.tools.shell.enabled=false` 时不注册；开启后仍需命令白名单
- [x] 所有工具补充参数 schema 与错误提示

**验收**

- [x] 8 个启用工具均有单测（`ToolExpansionTest` 8 例 + 既有 `ToolSafetyTest`）
- [x] 写操作越权（`../`、绝对路径）拒绝；大小超限拒绝
- [x] `http.post` 非白名单域名拒绝，且不发送请求体
- [x] `shell` 默认不注册，开启后仍受命令白名单与工作目录约束

**依赖**：CORE-01（统一注册表）

---

## CORE-03 多模型配置与路由

**标签**：`area/core` `prio/p0` `scope/5.1` · **状态：已完成**

**已完成（SDK）**

- `llm-sdk 5.1.0-SNAPSHOT` 新增 `MultiLlmAdapterApiImpl`：Provider 注册、模型入池、选路、协议适配、失败降级
- 复用既有 `LlmRouterImpl` 策略（轮询 / 最低延迟 / 加权 / 成本）
- 单元测试：`MultiLlmAdapterApiImplTest`

**已完成（chatnext）**

- SQLite `llm_provider` / `llm_model` 表与 CRUD：`/api/chat/llm/providers`、`/api/chat/llm/models`
- 会话级绑定：`PUT/GET /api/chat/conversations/{id}/model`
- 智能体级绑定：`GET /api/chat/llm/agents`、`PUT /api/chat/llm/agents/{agentId}`
- 解析顺序：显式模型 → 会话绑定 → 智能体绑定 → SDK 选路 → `default` → 第一个启用模型 → 旧单配置
- 降级接线：主模型无 token 产出即失败时，调用 SDK `fallbackModel` 切换并写 `progress` 事件
- 单轮 token 预算：`CHATNEXT_TOKEN_BUDGET`（默认 8000），超出时从最旧历史截断并写 `progress`
- 旧 `llm-settings.json` 首次启动自动迁移为 `default` 供应商与模型
- lite 工作台新增模型下拉，切换即写入会话绑定
- 保留 `/api/chat/settings/llm`，保存时同步 `default` 记录

- 完整前端多模型管理页与 agent 绑定页：`/models.html` + `/models.js`（供应商/模型 CRUD、连通性测试、智能体默认模型绑定），lite 侧栏入口
- 前端管理页与 e2e 覆盖：`e2e/tests/chat.spec.js`「模型管理页可新增供应商」

**背景**：单配置是日常使用的第一道墙，也无法做降级。

**验收**

- [x] 同一会话可在两个模型间切换，历史不丢
- [x] 主模型不可用时自动降级，前端可见降级提示
- [x] 旧配置文件升级后可直接启动

**依赖**：无

---

## CORE-04 附件与文档解析

**标签**：`area/core` `prio/p0` `scope/5.1` · **状态：已完成（会话删除级联待 CORE-05）**

**背景**：当前附件面板返回空数组（`StudioCompatController` 第 268 行），是 mock 遗留。

**交付**

- [x] `POST /api/chat/attachments`：上传、大小/类型校验、正文落 SQLite
- [x] 兼容完整前端 `POST /api/attachment/upload-batch`（files[]，返回 rawText/charCount 等）
- [x] 解析：PDF（PDFBox）、Markdown、TXT；解析失败返回可读错误
- [x] 会话内引用：POST 用 `attachmentIds`，完整前端用 `contextAttachments`，构建上下文时拼入
- [x] 附件列表/删除：`GET/DELETE /api/chat/attachments`
- [ ] 会话删除时级联删除附件（会话删除属于 CORE-05）

**验收**

- [x] 上传 Markdown 后提问，回答引用附件内容（实测回答「暗号：蓝鲸 42。」）
- [x] 超大文件与不支持类型被拒绝；PDF 文本提取有单测
- [x] 附件列表返回真实记录，删除生效

**依赖**：无（前端部分与 CORE-05 协同）

---

## CORE-05 会话生命周期

**标签**：`area/core` `prio/p0` `scope/5.1` · **状态：已完成**

**背景**：目前只能新建会话，长期使用会堆积且无法导出。

**交付**

- [x] 重命名、软删除、恢复：`PUT /conversations/{id}/title`、`DELETE /conversations/{id}`、`POST /conversations/{id}/restore`
- [x] 回收站与彻底删除：`GET /conversations/trash`、`DELETE /conversations/{id}/purge`（级联附件）
- [x] 导出 Markdown：`GET /conversations/{id}/export`，含消息与任务事件摘要
- [x] 标题与消息全文搜索：`GET /conversations/search?q=`
- [x] 任务事件分页：`GET /conversations/{id}/events/page?page=&size=`
- [x] lite 前端：搜索框、回收站切换、重命名/删除/导出/恢复/彻底删除

**验收**

- [x] 5 个操作在前端可用；软删后可在回收站恢复
- [x] 导出文件包含用户消息、助手消息、工具事件
- [x] 分页正确，事件总数单独返回

**依赖**：无

---

## ENG-01 版本单一来源

**标签**：`area/eng` `prio/p0` `scope/5.1` · **状态：已完成**

**背景**：5.0.2 出现 `/health` 与 UI 硬编码 5.0.0 的不一致。

**交付**

- [x] `/api/chat/health` 读取 jar `Implementation-Version`（`dc140e6` 已完成）
- [x] `lite.html` 版本改为 5.0.2（`dc140e6` 已完成）
- [x] 前端版本号从 `/health` 获取（lite 页启动时拉取并覆盖回退值；完整前端本身不展示版本号）
- [x] 发布校验：`VersionConsistencyTest` 随 `mvn verify` 执行，比对 pom / README / lite 回退版本 / compose 镜像 tag，并断言 health 从 jar 读取版本

**验收**

- [x] 版本不一致时 `mvn verify` 失败（`VersionConsistencyTest`）
- [x] `curl /api/chat/health` 返回当前 jar 版本（`version` 字段）

**依赖**：无（批次 1 先做）

---

## ENG-02 CI

**标签**：`area/eng` `prio/p0` `scope/5.1` · **状态：已完成（publish 需在仓库配置 secrets）**

**交付**

- [x] GitHub Actions：JDK 25 + Maven 缓存，`mvn -B -Dgpg.skip=true verify` 全量
- [x] 单独的 SSE 契约测试 job（`SseContractTest`）
- [x] tag 触发 Central 发布（`v*` 标签执行 `mvn -B deploy`，需 `MAVEN_CENTRAL_USERNAME/PASSWORD`、`MAVEN_GPG_PASSPHRASE`、`GPG_PRIVATE_KEY`）
- [x] 产物上传：jar、sources、javadoc、SBOM（CycloneDX `bom.json` / `bom.xml`）

**验收**

- [ ] 主分支与 tag 流水线全绿（推送后观察）
- [x] 契约变更未同步测试时 CI 失败（契约测试读取 `contracts/events.contract.json` 并校验字段与顺序）

**依赖**：ENG-01（版本校验先落地）

---

## ENG-03 Docker 实机验证

**标签**：`area/eng` `prio/p0` `scope/5.1` · **状态：文件就绪，待实机验证（本机未安装 Docker）**

**交付**

- [x] 多阶段 Dockerfile（构建 + 运行镜像，JRE 内置 curl）
- [x] `docker compose up --build` 一键启动，含 Ollama 可选 profile
- [x] 镜像内置健康检查 `/api/chat/health`（带令牌头，40s 启动宽限）
- [x] 数据卷挂载 `data/` 与 `workspace/`（`chatnext-data` 卷 + `./workspace`）
- [x] `.dockerignore` 排除 target/data/workspace 与日志

**验收**

- [ ] 干净环境启动后完成一次工具调用对话（需 Docker 环境）
- [ ] 重启容器后会话仍在（需 Docker 环境）

**依赖**：ENG-02

---

## ENG-04 文档六件套

**标签**：`area/eng` `prio/p0` `scope/5.1` · **状态：已完成**

**交付**

- [x] QUICKSTART / ARCHITECTURE / SSE / TOOLS / MCP / SECURITY（`docs/TOOLS.md` 新增，`ARCHITECTURE.md` 更新到 5.1）
- [x] CONTRIBUTING、CODE_OF_CONDUCT、SECURITY 报告流程（`SECURITY.md` 已含支持版本与报告方式）
- [x] Issue / PR 模板（`.github/ISSUE_TEMPLATE/*`、`.github/PULL_REQUEST_TEMPLATE.md`）
- [x] README 索引与版本矩阵（chatnext / llm-sdk / agent-sdk-mcp / context-spi / JDK）

**验收**

- [x] 文档中命令与当前代码一致（工具 8 个、MCP、多模型、会话、附件接口已核对）
- [x] 新增工具/MCP 有对应文档章节

**依赖**：CORE-01、CORE-02

---

## TEST-01 SSE 契约测试

**标签**：`area/test` `prio/p0` `scope/5.1` · **状态：已完成**

**交付**

- [x] 覆盖 `connected/token/thinking/progress/step/tool_call/complete/error`（逐事件校验契约声明与字段类型）
- [x] 校验顺序：`connected` 首事件；同 id 的 running 先于 done/error；terminal 唯一且位于末尾
- [x] 契约源唯一：`SseContractTest` 直接读取 `contracts/events.contract.json` 生成断言

**验收**

- [x] 契约变更未同步测试时 CI 失败（新增事件未声明、字段缺失或状态越界均失败）
- [x] MCP 工具调用与内置工具走同一 `tool_call` 路径，已由工具循环用例覆盖

**依赖**：ENG-02（批次 1 先建骨架）

---

## TEST-02 沙箱与越权

**标签**：`area/test` `prio/p0` `scope/5.1` · **状态：已完成**

**交付**

- [x] 路径穿越、绝对路径、符号链接逃逸（`ToolSafetyTest#fileToolsRejectSymlinkEscape` 等）
- [x] 私网/回环/链路本地地址、重定向（`HostGuard` 覆盖元数据地址、组播、`.local`/`.internal`；HTTP 工具禁止跟随重定向）
- [x] 写操作越权与大小上限（`file.write`/`file.patch` 绝对路径、越界、超限均拒绝且无副作用）
- [x] MCP stdio 命令白名单（越权命令与空命令均拒绝）

**验收**

- [x] 全部用例通过且无副作用（临时目录校验，共 49 例通过）
- [x] 拒绝路径均返回统一错误码（`IllegalArgumentException` → API 400 / `tool_call(error)`）

**依赖**：CORE-01、CORE-02

---

## TEST-03 前端 e2e

**标签**：`area/test` `prio/p0` `scope/5.1` · **状态：已完成（本地 6/6 通过）**

**交付**

- [x] Playwright：新建会话、发消息、工具调用展示
- [x] 停止生成、切换模型、附件上传（含附件列表查询）
- [x] 刷新后恢复会话与历史消息
- [x] 模型管理页新增供应商
- [x] 内置 mock LLM（`e2e/mock-llm.js`），无需真实模型即可确定性运行
- [x] CI `e2e` job：Node 20 + Chromium，报告与失败截图作为产物上传

**验收**

- [x] 6 条路径全部通过（`e2e/tests/chat.spec.js`，本地 `npx playwright test`）
- [x] 失败截图与 trace 入 CI 产物

**依赖**：CORE-03、CORE-04、CORE-05

---

## 发布检查单（5.1.0）

- [ ] 12 个 Issue 全部关闭
- [ ] 版本五处一致，tag `v5.1.0`
- [ ] Central 发布 `chatnext-core` 与 `ooder-agent-bom`
- [ ] Release Notes 含升级说明与不兼容项（无）
- [ ] Gitee / GitHub 同步，默认分支一致
