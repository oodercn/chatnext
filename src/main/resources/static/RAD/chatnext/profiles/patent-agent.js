/**
 * chatnext/profiles/patent-agent.js — 专利智能体独立入口页配置（Agent Profile）
 *
 * ★ G10(2026-09-19)：知识产权/专利域独立入口。与 finance-agent.js 共用同一套 chatnext 内核
 * （core/domains/ui/App/Boot），本文件只声明"本入口页的业务外观与能力域"，不改内核。
 *
 * 能力域：业务类（workMode=business）→ 与 finance-agent 同域不同入口；
 *        后端以 `entryProfile='patent-agent'` 为权威键（见 net.ooder.studio.chat.entry.EntryProfiles），
 *        旧 workMode 仅作派生兼容值（`business` 无法反推出是财务还是专利，故必须显式下发）。
 *
 * 对应运行体：独立节点 `agent-patent-8108`（A2A 执行体 `patent.review`）；
 *            业务工具（patent_parse_text / patent_form_review）与流程（patent-review-scene）
 *            当前仍在 ooder-pro 进程内，随本入口页一起被路由到。
 *
 * 加载约定：在 App.js **之前**、所有 chatnext ui 脚本之后引入（页面直接 script 标签）。
 *
 * @since G10 (2026-09-19)
 */
(function (global) {
    'use strict';

    var CN = global.ChatNext = global.ChatNext || {};

    global.CHATNEXT_PROFILE = {
        id: 'patent-agent',
        title: '专利智能体 · 审查交互台',
        welcomeTitle: '专利智能体 · 审查交互台',
        welcomeDesc: '上传专利文本进行形式审查，或直接输入你的专利任务',

        /** AI 回复行的发言人名称（气泡上方显示，便于业务人员辨识"谁在回答"） */
        agentName: '专利智能体',

        /**
         * 工作模式：business（业务侧）—— 与财务同能力域，决定场景集与流程路由口径。
         * ★ 派生兼容值：权威键是 `id`（本 profile 的 entryProfile），本字段将随 WorkMode 一并移除。
         */
        workMode: 'business',

        /** ★ 2026-10-19：一级页签只保留「全部/待办」（其余由筛选入口承担，保持单行） */
        tabIds: ['ALL', 'TODO'],

        /**
         * 快捷卡：**显式声明**（★ 2026-10-09 起这是**底座唯一口径**：`Welcome.js` 的内置清单已清空为
         * 通用空数组，业务卡一律由入口 profile 声明；原"不复用财务清单"的顾虑已从根上消除）。
         * 全部为**提示词卡**：点击即发消息，由场景意图分发路由到 PatentReviewChatScene / 相关工具。
         */
        cards: [
            { icon: 'ri-file-search-line', label: '专利形式审查', sub: '上传专利文本→判定形式缺陷',
              domain: 'patent', agent: 'patent', operation: 'query', dataDomain: 'patent',
              text: '专利形式审查：我要提交专利文本做形式审查，请先提取字段再按专利审查规则给出形式缺陷判定。' },
            { icon: 'ri-file-text-line', label: '专利文本字段提取', sub: '著录项目/权利要求结构化',
              domain: 'patent', agent: 'patent', operation: 'query', dataDomain: 'patent',
              text: '专利文本字段提取：请解析这份专利文本，输出著录项目、权利要求等结构化字段。' },
            { icon: 'ri-book-2-line', label: '审查规则查询', sub: '本地专利审查规则库',
              domain: 'patent', agent: 'patent', operation: 'query', dataDomain: 'patent',
              text: '审查规则查询：请依据本地专利审查规则库，说明形式审查的判定要点与常见缺陷类型。' },
            { icon: 'ri-flow-chart', label: '发起审查流程', sub: 'patent-review-scene 全流程',
              domain: 'patent', agent: 'patent', operation: 'write', dataDomain: 'patent',
              text: '专利慧眼：我要提交专利文本进行检索与审查（走完整审查流程）。' }
            ],

            /**
            * ★ 2026-10-09（剥离业务污染 R-3）：**专利场景由本入口声明**。
            * 原 `patent-review-scene` 内联在通用底座 `ui/ScenePicker.js` 的场景目录里
            * ⇒ 非专利入口（codeAgent/研发/工作台）的场景下拉里也会出现"专利慧眼"。
            * 现底座只留通用/设计场景，本入口自述专属场景（与下端 `patent-review-scene` 一致）。
            */
            scenes: [
            { id: 'patent-review-scene', desc: '专利慧眼', icon: 'ri-file-search-line',
              prompt: '专利慧眼：我要提交专利文本进行检索与审查。' }
            ],

        /** 附件上传端点：专利走通用多附件端点（PatentReviewChatScene 内部也注入同一端点） */
        uploadUrl: '/api/attachment/upload-batch',

        /** 设计器产出卡（软件行业用；专利不启用） */
        designerCard: false,

        /** KB 管理入口（知识库列表 / 文档详情 / 检索 抽屉）—— 专利依赖 knowledge/patent-examination/ */
        kbEntry: true,

        /**
         * 页面级插件开关：与财务页同口径（本页 business 域无流程设计语义 → 不启用 bpm 上下文/守卫；
         * 但专利审查是真实流程，且含 FILE_UPLOAD 人工确认 → 启用流程快照与人工操作插件）。
         */
        plugins: { flowSnapshot: true, designerCard: false, propertyCard: true, bpmView: true, humanOps: true }
    };

    console.log('[ChatNext.Profile] patent-agent 已加载');
})(window);
