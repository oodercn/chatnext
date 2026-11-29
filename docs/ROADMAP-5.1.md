# chatnext 5.1 路线图（下一期开源范围）

- 基线：5.0.2（2026-11-29 发布）
- 许可：MIT
- 状态：规划中，未开始实现
- 关联：`docs/RELEASE-5.0.0.md`、`docs/ARCHITECTURE.md`、`docs/SSE.md`、`docs/BACKLOG-5.1.md`

## 1. 定位

5.0 解决“能不能跑起来”，5.1 解决“能不能每天用”。

一句话目标：**接得住真实工具、真实模型、真实文件**——一次启动即可完成带附件、跨工具、可回溯的日常任务。

## 2. 范围总览

| 层级 | 内容 | 是否进入 5.1 |
|---|---|---|
| P0 | MCP 客户端、工具扩展到 8 个、多模型配置与路由、附件解析、会话生命周期、工程化与测试 | 是 |
| P1 | 本地知识库/RAG、技能市场、OpenAI 兼容服务端、一键发行包、可观测性 | 否，5.2 预告 |
| 不做 | 企业 BPM 真实对接、多租户/SSO/细粒度 RBAC、商业行业域、分布式 VFS/集群、平台侧服务 | 否，5.3+ |

## 3. P0 工作项

### 3.1 能力

| ID | 标题 | 内容 | 验收 |
|---|---|---|---|
| CORE-01 | MCP 客户端 | 新增 `chatnext-mcp`：stdio 与 HTTP/SSE 两种传输；工具发现、参数 schema 映射、白名单、超时与取消；MCP 工具与内置工具统一进 `ToolRegistry` | 接入 ≥2 个公开 MCP Server，完成一次真实调用；未在白名单的 Server 拒绝启动 |
| CORE-02 | 工具扩展 3→8 | 新增 `file.list`、`file.write`、`file.patch`、`http.post`（域名白名单）、`json.query`；`shell` 实现但默认关闭 | 8 个工具均有单元测试与越权测试；写操作限制在 `CHATNEXT_WORK_DIR` |
| CORE-03 | 多模型配置与路由 | 模型列表 CRUD；按 agent 绑定模型；失败降级与重试；单轮 token 预算；保留单配置模式的兼容读取 | 同一会话可在两个模型间切换；主模型不可用时自动降级并记录事件 |
| CORE-04 | 附件与文档解析 | 上传接口 + 本地存储；PDF/MD/TXT 解析为文本；附件按会话引用并拼入上下文 | 上传 PDF 后提问，回答引用附件内容；超大文件有截断与提示 |
| CORE-05 | 会话生命周期 | 重命名、删除、导出 Markdown、标题搜索；任务事件分页 | 前端可完成全部操作；删除为软删并可恢复 |

### 3.2 工程化

| ID | 标题 | 内容 | 验收 |
|---|---|---|---|
| ENG-01 | 版本单一来源 | `/api/chat/health` 读取 jar `Implementation-Version`；UI 版本从 health 获取；README/镜像 tag 对齐 | pom、health、UI、README、镜像 tag 五处一致 |
| ENG-02 | CI | GitHub Actions：JDK 25 构建、单测、SSE 契约测试、打包；tag 触发 Central 发布 | 主分支与 tag 流水线全绿 |
| ENG-03 | Docker 实机验证 | `docker compose up --build` 在干净环境跑通，镜像内置健康检查 | 容器内完成一次工具调用对话 |
| ENG-04 | 文档六件套 | QUICKSTART / ARCHITECTURE / SSE / TOOLS / MCP / SECURITY；补 CONTRIBUTING、Issue 模板 | 文档中的命令逐条可复现 |

### 3.3 测试

| ID | 标题 | 内容 | 验收 |
|---|---|---|---|
| TEST-01 | SSE 契约测试 | 覆盖 `connected/token/thinking/progress/step/tool_call/complete/error` 八类事件与顺序保证 | 契约文件与测试同源，改契约即失败 |
| TEST-02 | 沙箱与越权 | 路径穿越、符号链接、私网地址、重定向、写越权 | 全部用例通过且不产生副作用 |
| TEST-03 | 前端 e2e | Playwright：新建会话、发消息、工具调用、停止生成、切换模型 | 5 条主路径稳定通过 |

## 4. P1 预告（5.2）

- 本地知识库 / RAG：基于已开源的 `ooder-lucene`，可选向量检索
- 技能市场：基于 `skills-framework` 做安装、启停、版本管理
- OpenAI 兼容服务端：`/v1/chat/completions`，可被第三方客户端调用
- 一键发行包：自带 JRE 的压缩包与桌面壳
- 可观测性：任务回放、模型用量统计

## 5. 开源边界

| 类别 | 模块 |
|---|---|
| 本期开源 | chatnext 全量、`agent-sdk-mcp`（MCP 客户端）、`llm-sdk` 多模型路由实现、`ooder-agent-bom` |
| 已开源可复用 | agent-sdk 全家桶、skills-framework + skill-*、scene-engine + 6 适配器、ooder-common、ooder-sc-sdk、domain-spi/lucene/a2a |
| 下期候选 | `a2ui-mvp-core/web`、`skill-center`、`ooder-authz-core`（先开 PDP 契约）、`ooder-codegen-core`（模板引擎部分） |
| 不开源 | `ooder-biz-*`、`ooder-domain-finance/decision/form/org/bpm`、`aiserver`、`im-ai`、`console-ai`、`bpm-server`、`vfs-*`、`org-server`、`lucene-server`、`cluster`、`ouc-core` |

## 6. 发布物与版本策略

- **发布节奏（已定）**：5.0.2 是 5.0 线最后一个版本，不单独发 5.0.3。health 版本来源等收尾修复随 5.1.0 一起发布。
- 拆分为 `chatnext-core`（编排 / 工具 / 存储，供二次开发）与 `chatnext-app`（可执行应用）。
- Central 只发布 `chatnext-core` 与 `ooder-agent-bom`；可执行应用走 GitHub/Gitee Release 与容器镜像。
- 版本保持 5.x 语义化；SDK/引擎与 chatnext 同批发布，标签统一 `v5.1.0`。
- SSE 契约只增不改；配置项只增不改；SQLite 提供迁移脚本。

## 7. 完成定义

1. 一条命令启动，接入 ≥2 个 MCP Server 与 Ollama/OpenAI 双模型，完成一次带附件的多轮任务。
2. 8 个工具全部具备沙箱与越权测试；CI 全绿；Docker 在干净环境跑通。
3. SSE 八类事件契约测试通过；前端 5 条主路径 e2e 通过。
4. 文档六件套齐全，命令可复现。
5. 版本五处一致（pom / health / UI / README / 镜像 tag）。

## 8. 风险与取舍

| 风险 | 处理 |
|---|---|
| MCP stdio 会启动外部进程 | 默认仅允许白名单命令；工作目录隔离；启动前打印将要执行的命令 |
| 写工具被滥用 | 默认限制在 `CHATNEXT_WORK_DIR`；危险操作要求显式确认事件 |
| 模型兼容性差异 | 以 llm-sdk 驱动矩阵为准，新增模型需补连通性与工具调用用例 |
| 范围膨胀 | 5.1 只做 P0；P1 一律进 5.2 待办，不插入本期 |
| 商业资产外泄 | 提交前跑 `secret-scan.ps1`；`ooder-biz-*` 不进入本仓 |
