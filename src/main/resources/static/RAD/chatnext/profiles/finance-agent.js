/**
 * chatnext/profiles/finance-agent.js — 财务智能体独立入口页配置（Agent Profile）
 *
 * ★ 2026-10-19（A/B/C 收口）：**A 层只保留结构性配置**。
 *   业务卡片 / 场景 / 欢迎文案 / 执行体与场景展示名 / 公司兜底清单，全部迁到 B 领域包
 *   `ooder-domain-finance/src/main/resources/chatnext/profile-decl/finance-agent.json`；
 *   页面在 App.js 之前同步加载 `/api/studio/chat/profile.js?profile=finance-agent` 覆盖到
 *   `window.CHATNEXT_PROFILE`。B 声明缺失时页面仍可启动，只是没有业务卡/场景（fail-closed）。
 *
 * 本文件保留：入口 id、布局/工作模式、插件开关、上传端点、公司选择器/配置面板开关、
 *   发送链参数提供者（extraParams）—— 这些是页面结构，不是业务数据。
 *
 * @since T6-1 (2026-09-14)
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'finance-agent',

        layout: 'chat',
        chatPane: true,

        /**
         * 工作模式：business（财务/业务侧），决定场景集与流程路由口径。
         *
         * ★ C6(2026-09-16)：**临时兼容值** —— 三模式维度已确认废弃（设计文档 §3.4.6-D3），
         * 本字段当前仍生效（场景可见性 / 管线选择），将随 `WorkMode` 一并移除；**勿新增依赖**。
         */
        workMode: 'business',

        /** 会话列表一级页签白名单（页面结构，非业务数据）。
         *  ★ 2026-10-19：只保留「全部/待办」（其余由「筛选」入口承担，与控制台单行布局对齐）。 */
        tabIds: ['ALL', 'TODO'],

        /** 公司主体选择器（财务专属：日报模板按主体匹配）。 */
        companyPicker: true,

        /**
         * ★ 2026-10-09（剥离业务污染 R-1）：**财务智能体准入门改为按 profile 启用**。
         * 只有显式声明 `agentGate: true` 的入口才走财务准入分流。
         */
        agentGate: true,

        /** ★ 2026-09-14 配置管理弹窗（公司维护 / 日报模板 / 定时任务 / 外部接入 / 人员授权 / 其他）。 */
        configPanel: true,

        /**
         * ★ 2026-09-30：console.ai 统一管理台入口（顶栏按钮，仅本入口页显示）。
         */
        consoleEntry: { url: 'http://console.ai.heb10010.com:9890/', label: 'console.ai 控制台' },

        /** 附件上传端点（财务单据）。 */
        uploadUrl: '/api/bank-statement/upload',

        /**
         * ★ T10-6 B7a(2026-09-16)：页面级**参数提供者** —— 发送链、场景流程直启、附件上传共用。
         * 取值真源是 CompanyPicker（与实例 `get()` 同源）。
         */
        extraParams: function () {
            var picker = global.ChatNext && global.ChatNext.CompanyPicker;
            var acct = (picker && typeof picker.current === 'function') ? (picker.current() || '') : '';
            return acct ? { accountName: acct } : {};
        },

        /** 设计器产出卡（软件行业用；财务不启用）。 */
        designerCard: false,

        /** ★ T8-1：KB 管理入口（知识库列表 / 文档详情 / 检索 抽屉）。 */
        kbEntry: true,

        /**
         * ★ T10-6 B3(2026-09-15)：页面级插件开关。
         * 财务业务会真实跑流程（单据转换/回款核销等 flow_* 事件）→ 启用 flowSnapshot。
         */
        plugins: { flowSnapshot: true, designerCard: false, propertyCard: true, bpmView: true, humanOps: true, console: true }
    };

    console.log('[ChatNext.Profile] finance-agent 已加载（结构配置；业务数据由 B 声明覆盖）');
})(window);
