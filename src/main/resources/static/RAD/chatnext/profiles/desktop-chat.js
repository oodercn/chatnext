/**
 * chatnext/profiles/desktop-chat.js —— **桌面端专用左栏对话页**（`desktop-chat.html`）页面级配置
 *
 * 定位（2026-10-01，用户决策）：
 *   桌面端**左栏只保留一个对话宿主页**；右栏页面一律不再承载对话（右栏 = 设计器与工具面），
 *   左右交互经 A2A（页面侧 `ui/DesignerBridge.js` ↔ 左栏侧 `ui/ContextBadge.js` ↔ 壳 `ctx.*`）。
 *
 * 与既有 6 个"域页"（dev-agent / finance-agent / patent-agent / kb-agent / chat-agent /
 * codeagent-agent）的关系：**本页是唯一宿主**，域通过 `?domain=` 参数**复用它们的 profile**
 * （见 `desktop-chat.html` 顶部的域引导），因此**不复制任何域配置** —— 域的能力差异仍由既有
 * profile 文件承担（单一真源）。
 *
 * 与右栏设计器页的对照：右侧页声明 `chatPane:false`（骨架里不建对话），本页显式声明
 * `chatPane:true`（承载对话），两者共同构成"对话只在左栏"的可判定事实。
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'desktop-chat',
        title: '对话 · 桌面端左栏',
        welcomeTitle: '对话',
        welcomeDesc: '右侧是设计器与工具；此处是唯一对话入口，改动经 A2A 直接落到右侧',
        agentName: '桌面助手',

        /** ★ 对话为主（唯一对话宿主） */
        layout: 'chat',
        /** ★ 显式声明承载对话（与右侧设计器页的 `chatPane:false` 成对，便于门禁判定） */
        chatPane: true,

        /** 工作模式：通用（与 chat-agent 同口径的兼容标记，勿新增依赖） */
        workMode: 'chat',

        /** 快捷卡：桌面端最高频的几件事 */
        cards: [
            // ★ 2026-11-14（教育平台演示）：按课件“通用问答 4 卡”口径，移除「数据决策」导航卡
            //   （原 2026-10-17 为数据决策图集添加；决策域不在研发+教育演示范围内）。
            { icon: 'ri-layout-madas-line', label: '改这个页面', sub: '用当前右侧页面作为上下文',
              text: '基于当前右侧打开的页面，说明你想改什么。' },
            { icon: 'ri-flow-chart', label: '看流程', sub: '当前流程结构/状态',
              text: '说明当前流程的结构与各节点状态。' },
            { icon: 'ri-code-s-slash-line', label: '看代码', sub: '当前工程/文件',
              text: '结合当前右侧工程与文件，帮我分析这段代码。' },
            { icon: 'ri-question-answer-line', label: '知识问答', sub: '基于知识库回答',
              text: '知识问答：请基于知识库回答我的问题。' }
        ],

        /** 桌面端对话页无公司主体 / 无配置面板 / 无默认上传端点 */
        companyPicker: false,
        configPanel: false,
        uploadUrl: null,
        designerCard: false,
        kbEntry: true,

        /**
         * 插件开关（沿用 chat-agent 的已验配置）：
         * 通用对话无流程设计语义 ⇒ 不启用 bpm 上下文/守卫；但会命中后端场景流程事件
         * ⇒ 保留 `flowSnapshot`（空树时零开销）。
         */
        plugins: { flowSnapshot: true, designerCard: false, propertyCard: true, bpmView: true, humanOps: true,
            dynamicGraphics: true }
    };

    console.log('[ChatNext.Profile] desktop-chat 已加载（layout=chat，桌面端唯一对话宿主）');
})(window);
