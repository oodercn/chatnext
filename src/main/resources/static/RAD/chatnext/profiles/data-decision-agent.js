/**
 * chatnext/profiles/data-decision-agent.js —— **数据决策智能体**入口配置（desktop-chat 宿主）
 *
 * ★ 2026-10-19（A/B/C 收口）：**A 层只保留结构性配置**。
 *   8 张决策卡（含取数提示词）/ 场景 / 欢迎文案，全部迁到 B 领域包
 *   `ooder-domain-finance/src/main/resources/chatnext/profile-decl/data-decision-agent.json`；
 *   页面在 App.js 之前同步加载 `/api/studio/chat/profile.js?profile=data-decision-agent` 覆盖到
 *   `window.CHATNEXT_PROFILE`。B 声明缺失时页面仍可启动，只是没有决策卡（fail-closed）。
 *
 * 定位：以「数据决策」为中心的只读分析入口 —— 财务、研发管理（进度）、技术（业务逻辑/部署）三条主线，
 *   统一以**图表 + 图标**呈现。图形由 `render_chart(spec)` / `render_svg_paper` 下发，
 *   前端由独立渲染器 `ui/DynamicGraphics.js` 运行时编译。
 *
 * 入口：
 *   · 直链：`/data-decision-agent.html`（别名页 → `desktop-chat.html?domain=decision`）
 *   · 宿主：`/desktop-chat.html?domain=decision`
 *
 * 权限口径（域权限 P2-P6）：
 *   本入口对应运行域 `rt:decision` —— **只读**：可查看财务汇总/工程与部署状态；
 *   禁止写、禁止重启、禁止改代码。字段级敏感项由 `domain.yaml#fieldPolicies` 掩码/拒读。
 *
 * @since 2026-10-17（数据决策 Agent 图形集成）
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'data-decision-agent',

        layout: 'chat',
        chatPane: true,
        /** 兼容标记（决策入口按 chat-pipeline 兜底，勿新增 workMode 依赖） */
        workMode: 'chat',

        /** ★ 2026-10-19：一级页签只保留「全部/待办」（其余由筛选入口承担，保持单行） */
        tabIds: ['ALL', 'TODO'],

        /** 决策入口无公司主体 / 无配置面板 / 无上传端点 */
        companyPicker: false,
        configPanel: false,
        uploadUrl: null,
        designerCard: false,
        kbEntry: true,

        /** 只读分析：保留流程快照与属性/流程视图，不启用设计器写动作 */
        plugins: { flowSnapshot: true, designerCard: false, propertyCard: true, bpmView: true, humanOps: true,
            dynamicGraphics: true }
    };

    console.log('[ChatNext.Profile] data-decision-agent 已加载（结构配置；业务卡片由 B 声明覆盖）');
})(window);
