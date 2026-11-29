/**
 * chatnext/profiles/chat-agent.js — 通用问答（chat）独立入口页配置（Agent Profile）
 *
 * 定位：与 finance-agent / dev-agent 共用同一套 chatnext 内核（core/domains/ui/App/Boot），
 *      仅通过 profile 差异装配出"通用问答"入口页 —— 即"另行独立的页面保留 chat"的载体。
 *
 * 与旧体系的关系：旧 RAD.ftl + NlpChatInline 的三模式壳（chat/architect/business 模式条、
 * Ctrl+1/2/3、#/mode/x hash）不再承载 chat；chat 交互统一由本页（chatnext）承担。
 *
 * 加载约定：在 App.js **之前**引入（页面直接 script 标签）。
 *
 * @since 2026-09-15 独立页面收口（chat 模式迁出旧壳）
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'chat-agent',
        title: '通用问答智能体 · 对话交互台',
        welcomeTitle: '通用问答智能体',
        welcomeDesc: '直接输入你的问题，或选择下方快捷方式开始',

        /** AI 回复行的发言人名称（气泡上方显示） */
        agentName: '智能助手',

        /**
         * 工作模式：chat（通用问答）。
         * 说明：三模式维度正在废弃（统一工具装载 + 统一意图分发），此字段暂作兼容标记，
         * 统一完成后不再参与路由裁剪。
         *
         * ★ C6(2026-09-16)：**临时兼容值** —— 三模式维度已确认废弃（设计文档 §3.4.6-D3），
         * 本字段当前仍生效（场景可见性 / 管线选择），将随 `WorkMode` 一并移除；**勿新增依赖**。
         */
        workMode: 'chat',

        /** ★ 2026-10-19：一级页签只保留「全部/待办」（其余由筛选入口承担，保持单行） */
        tabIds: ['ALL', 'TODO'],

        /** 通用问答快捷卡（点击即发送对应提示词） */
        cards: [
            { icon: 'ri-question-answer-line', label: '知识问答', sub: '基于知识库回答',
              text: '知识问答：请基于知识库回答我的问题。' },
            { icon: 'ri-search-eye-line', label: '知识库检索', sub: '定位原文与出处',
              text: '知识库检索：帮我检索相关资料并给出出处。' },
            { icon: 'ri-upload-cloud-line', label: '文档上传索引', sub: '上传并建立索引',
              text: '知识库维护：我要上传知识文档并建立索引。' },
            { icon: 'ri-flow-chart', label: '流程查询', sub: '可用流程与执行状态',
              text: '流程查询：当前有哪些可用流程？我的任务执行到哪一步了？' },
            { icon: 'ri-file-text-line', label: '文档解析', sub: '解析附件内容',
              text: '文档解析：请解析我上传的文档并总结要点。' },
            { icon: 'ri-robot-2-line', label: '任务协助', sub: '拆解并推进任务',
              text: '任务协助：帮我把这个需求拆解为可执行步骤。' }
        ],

        /** 通用问答不涉及公司主体（财务专属能力） */
        companyPicker: false,

        /** 通用问答无配置面板（财务专属能力） */
        configPanel: false,

        /** 无默认上传端点（附件按需由工具链处理） */
        uploadUrl: null,

        /** 设计器产出卡（软件行业用；问答不启用） */
        designerCard: false,

        /** KB 管理入口 */
        kbEntry: true,

        /**
         * ★ T10-6 B3(2026-09-15)：页面级插件开关。
         * 本页 workMode=chat（通用问答）**无流程设计语义** → 不启用 bpm 上下文/守卫插件；
         * ★ T10-6 B4(2026-09-15)：但通用问答同样会命中后端场景流程（flow_* / flow_tool_* 事件）→
         * 启用 `flowSnapshot`（流程状态快照，跨刷新重建时间线）。空树会话（纯问答）零网络开销：
         * 插件仅在事件树非空时才写（见 plugins/flow/FlowSnapshot.js）。
         *
         * ★ T10-6 B7b(2026-09-16)：`designerCard:false` —— 本页设计器产出卡关闭（改造前同；
         *   显式声明优先于插件注册表的 defaultEnabled，故本页不装配该插件）。
         * 其余三个下沉插件（propertyCard / bpmView / humanOps）与改造前实际启用范围一致（均开启）。
         * 矩阵对照（改造前 → 改造后）：designerCard 关 / propertyCard 开 / 时间轴「BPM 视图」在 /
         *   人工操作码分流与待办端点生效。
         */
        plugins: { flowSnapshot: true, designerCard: false, propertyCard: true, bpmView: true, humanOps: true }
    };

    console.log('[ChatNext.Profile] chat-agent 已加载');
})(window);
