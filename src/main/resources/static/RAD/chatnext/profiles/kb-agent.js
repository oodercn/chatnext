/**
 * chatnext/profiles/kb-agent.js — 知识库智能体（独立 chat 模式）入口页配置（Agent Profile）
 *
 * 定位（★ T9-2(2026-09-16)，依据设计文档 §3.4.0-B 目标形态）：
 *   与 dev-agent / chat-agent / finance-agent 共用**同一套 chatnext 内核**（core/domains/ui/App/Boot），
 *   仅通过 profile 差异装配出「知识库问答」入口页 —— 知识库**独立 chat 模式**：
 *     ① 对话为主界面（MessageList / Composer / ConfirmBar，均由内核装配）；
 *     ② docview 伴随渲染（沿用内核既有 DocPanel + SvgViewer + DocCtxDomain 链路，本 profile 不需额外开关）；
 *     ③ 知识抽屉 KbPanel 作为**知识侧栏 / 人工审核闸门**（检索/血缘/质量分/候选审核），由 `kbEntry` 驱动；
 *     ④ 检索与分类由 **NLP 主导**（用户自然语言提问 → LLM 决定 kb_search / kb_get / kb_upsert /
 *        kb_report_gap 动作）；检索结果的增强（重排/摘要/关联/缺口提示）属 T9-3 范围，本批只接入现有链路。
 *
 * 加载约定（**显式加载 KbPanel**，勿删）：
 *   入口页 `kb-agent.html` 必须在 App.js **之前**同时引入：
 *     · `/shared/chatnext-base/ui/KbPanel.js`      ← 本 profile `kbEntry:true` 的依赖脚本
 *     · `/RAD/chatnext/profiles/kb-agent.js`       ← 本文件（profile 须在 App.js 之前）
 *   原因：App.js 按 `profile.kbEntry` × `ChatNext.KbPanel` 判定装配（见 App.js 的 kbPanel 装配点）；
 *   若 `kbEntry:true` 而 KbPanel.js 未加载 → 装配器告警「KB 面板未装配」且抽屉不可用。
 *   （现状：`chat-agent.html` 未引入 KbPanel.js，属已登记的不一致；本页显式引入以消除该告警。）
 *
 * workMode：chat（知识问答口径）。后端场景白名单已含 `kb-maintain-pipeline` / `knowledge-init-pipeline`
 *   （见 StudioChatRouter），工具面能力 `kb-center` 已就绪 —— 本批**不改后端**。
 *
 * @since T9-2 (2026-09-16)
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'kb-agent',
        title: '知识库智能体 · 知识问答台（新架构）',
        welcomeTitle: '知识库智能体',
        welcomeDesc: '用自然语言提问，检索与整理交给智能体；命中的知识会在对话内以文档视图伴随呈现',

        /** AI 回复行的发言人名称（气泡上方显示） */
        agentName: '知识智能体',

        /**
         * 工作模式：chat（知识问答）。
         * 说明：三模式维度正在废弃（统一工具装载 + 统一意图分发），此字段暂作兼容标记，
         * 知识场景是否命中由**关键词预路由**（`knowledge/intent-keyword-route-config.json`）+ 意图分发决定。
         *
         * ★ C6(2026-09-16)：**临时兼容值** —— 三模式维度已确认废弃（设计文档 §3.4.6-D3），
         * 本字段当前仍生效（场景可见性 / 管线选择），将随 `WorkMode` 一并移除；**勿新增依赖**。
         */
        workMode: 'chat',

        /** ★ 2026-10-19：一级页签只保留「全部/待办」（其余由筛选入口承担，保持单行） */
        tabIds: ['ALL', 'TODO'],

        /**
         * 知识库快捷卡 —— 两种语义（★ T11(2026-09-16) 起区分，与其他入口页一致）：
         *   · **提示词卡**（有 `text`）：点击即发送，交由 NLP（LLM + 工具面）主导检索/分类/沉淀；
         *   · **本地动作卡**（有 `action`）：点击不发消息，直接打开对应消费面（`openKb` → KbPanel 抽屉）。
         * 语义口径：提示词卡只是**自然语言起点**，不做表单/分类选择 ——
         * 「检索什么、如何分类、要不要建候选」一律由 NLP（LLM + 工具面）决定。
         * 「候选审核」卡为本地动作：审核闸门是 KbPanel 的既定职责（本 profile 头注释 §③），
         * 却原先没有任何卡片指向它 → 补一张直达卡（对齐"入口↔消费"）。
         */
        cards: [
            { icon: 'ri-question-answer-line', label: '知识检索问答', sub: '自然语言提问 · 给出处',
              text: '知识检索问答：请基于知识库回答我的问题，并给出出处（文档标题与原文位置）。' },
            { icon: 'ri-book-2-line', label: '按分类浏览知识', sub: '分类梳理 · 适用范围',
              text: '分类浏览：请按分类梳理知识库里已有哪些知识，并说明各自的适用范围。' },
            { icon: 'ri-error-warning-line', label: '知识缺口上报', sub: '未命中则记录缺口',
              text: '知识缺口上报：我这个问题知识库里没有答案，请把它记录为知识缺口并给出补充建议。' },
            { icon: 'ri-upload-cloud-line', label: '文档解析与入库', sub: '解析文档 · 建立索引',
              text: '文档入库：请解析我提供的文档要点，抽取可复用条目并纳入知识库索引。' },
            { icon: 'ri-checkbox-circle-line', label: '候选审核', sub: '打开审核队列 · 采纳/修订/驳回',
              action: 'openKb', tab: 'review' }
        ],

        /** 知识问答不涉及公司主体（财务专属能力） */
        companyPicker: false,

        /** 知识问答无配置面板（财务专属能力） */
        configPanel: false,

        /**
         * ★ 2026-11-20（对齐财务附件回传）：聊天内附件直传知识库。
         * 后端 `POST /api/v1/knowledge/attachments`：解析文本 → 入**候选池（PENDING）**，
         * 由 KbPanel「候选审核」采纳/修订/发布后才成为可检索文档。
         * 返回 `{success, kind:'kb', files:[{fileName,charCount,candidateId}]}`，
         * AttachmentBar 按"业务结果"回显，不触发意图分发。
         */
        uploadUrl: '/api/v1/knowledge/attachments',

        /**
         * ★ 2026-11-20：附件回传的**目标知识库**与结果类型。
         * - uploadParams.kbId：显式目标库（教育资源库）。后端对不存在/无权限的 kbId 返回 404/403，
         *   不再静默回落到「对话沉淀」；需要改投其它库时只改这里。
         * - resultKind：AttachmentBar 据此把响应当"知识库业务结果"回显（不触发意图分发）。
         * - uploadAccept：前端格式白名单；后端 FileParseService 仍做二次校验。
         */
        uploadParams: { kbId: 'kb_e385c740c7d14a77' },
        resultKind: 'kb',
        uploadAccept: '.md,.markdown,.txt,.csv,.json,.log,.pdf,.doc,.docx,.xls,.xlsx,.ppt,.pptx,.html,.htm',

        /**
         * ★ T9-2：KB 抽屉（知识侧栏）入口开关。
         * true → App 显示顶栏触发按钮并装配 KbPanel（依赖脚本见文件头「加载约定」）。
         * 定位：人工审核闸门（候选采纳/修订/拒绝/发布）+ 检索/血缘/质量分核对，
         * 不承担"主检索入口"职责（主口径是对话内的 NLP 主导检索）。
         */
        kbEntry: true,

        /**
         * ★ T9-2：发送前自动检索知识库（kbAutoSearch）。知识模式**默认开启**。
         * 命中即以 `context.kbReferences` 随 ChatRequest 下发，并在对话内展示「知识引用」块；
         * 命中的 `kbHitLogId` 用于后续反馈回写（飞轮口径见 §3.4.0-B）。
         *
         * 阈值口径（沿用 `profiles/bpmview.js` 现有写法，**不用 threshold=0 掩盖问题**）：
         *   threshold=0.0 = 不过滤、按相似度排序取 topK —— 因为当前环境是**本地测试嵌入（测试替身）**，
         *   相似度绝对值极低（实测 ≈0.02~0.05），沿用产品默认 0.7 会恒空；
         *   **生产**接入真实 embedding 后必须上调（建议 0.3~0.7）。
         *
         * ★ T11(2026-09-16) 已生效（原 T9-2 结论"只有 MiniChat 消费、本页不生效"随内核上收而失效）：
         *   内核 `App` 发送链已消费该字段 —— 发送前 `POST /api/v1/knowledge/search`，命中以
         *   `context.kbReferences` / `context.kbHitLogId` 随 ChatRequest 下发（**与 MiniChat 同形同键**；
         *   见 `App._kbAutoSearchConfig / _kbSearchKnowledge / _startStream / _mergeContextParam`），
         *   并在对话内显示「知识引用」行；检索失败/为空**不阻断发送**且给出显式提示（不静默）。
         */
        kbAutoSearch: { enabled: true, topK: 5, threshold: 0.0 },

        /**
         * ★ T9-2：页面级插件开关（通用键名；判定见 core/PluginResolver#resolve）。
         * 知识问答**无流程设计 / 属性编辑语义** → 与知识无关的插件一律关闭：
         *   · `designerCard:false`  —— 不出设计器产出卡（与 chat-agent 同口径）
         *   · `propertyCard:false`  —— 不出属性建议卡（知识场景无流程属性可建议）
         *   · `bpm:false`           —— 不装配 BPM 流程上下文/守卫插件
         *   · `bpmView:false`       —— 时间轴不注册「BPM 视图」扩展动作（本页不面向流程编排）
         *   · `humanOps:false`      —— 不注册 BPM 人工操作码/待办端点；知识审核走 KbPanel 审核页 +
         *                             后端候选 REST（不走 BPM 委托/转办链路）。未注册码在内核走既有兜底
         *                             路径（有 node → HumanStore 续跑链，否则 /confirm），不会静默失败。
         *   · `flowSnapshot:true`   —— 知识入库/维护会命中后端场景流程（如 kb-maintain-pipeline 的人工
         *                             复核节点），保留流程状态快照以支持刷新后重建时间线（与 chat-agent 同口径）
         */
        plugins: { flowSnapshot: true, bpm: false, designerCard: false, propertyCard: false,
                   bpmView: false, humanOps: false }
    };

    console.log('[ChatNext.Profile] kb-agent 已加载');
})(window);
