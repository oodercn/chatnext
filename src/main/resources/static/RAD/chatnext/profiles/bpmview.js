/**
 * chatnext/profiles/bpmview.js — BPM 视图内嵌对话（bpmview 独立页抽屉）配置（Agent Profile）
 *
 * 与 dev-agent.js / finance-agent.js 同结构：**同一套 chatnext 内核**（core / ui / domains），
 * 差异只在页面级业务配置。本 profile 供 `MiniChat` 使用（不是完整 App 工作台）。
 *
 * 场景定位：BPM 独立页右侧抽屉内的**流程内对话** —— 在当前打开的流程里加节点 / 改审批 /
 *          连路由等（写作类工具经 BpmPageChannelManager 推画布实时渲染）。
 *
 * 加载约定：在 MiniChat.js **之前**引入（宿主页 bpmview.html 直接 script 标签）。
 *
 * @since T7-3 (2026-09-15)
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'bpmview',
        title: '流程对话（BPM 视图）',
        welcomeTitle: '流程对话（BPM 视图）',

        /** AI 回复行的发言人名称（气泡上方显示） */
        agentName: '流程智能体',
        welcomeDesc: '描述你要对当前流程做的改动（加节点 / 改审批人 / 连路由），回车发送',

        /**
         * 工作模式：architect —— 与 BPM 设计态同口径（决定后端场景集与流程路由）。
         * MiniChat 用它作为 ChatRequest.workMode。
         *
         * ★ C6(2026-09-16)：**临时兼容值** —— 三模式维度已确认废弃（设计文档 §3.4.6-D3），
         * 本字段当前仍生效（场景可见性 / 管线选择），将随 `WorkMode` 一并移除；**勿新增依赖**。
         */
        workMode: 'architect',

        /** 抽屉宽度有限，不投放快捷卡 */
        cards: [],

        /** 流程场景不涉及公司主体（财务专属能力） */
        companyPicker: false,

        /** 无默认上传端点（附件/表单类确认由宿主另行接入） */
        uploadUrl: null,

        /** MiniChat 不渲染设计器产出卡（无消息容器之外的产出面板） */
        designerCard: false,

        /** KB 管理入口由完整工作台承载 */
        kbEntry: false,

        /**
         * ★ T7-4：发送前自动检索知识库（kbAutoSearch）。
         * 命中即以 context.kbReferences 随 ChatRequest 下发，并在对话内展示「知识引用」块；
         * threshold=0.0 表示不过滤、按相似度排序取 topK（本地嵌入为测试替身、分数绝对值偏低；
         * 生产接入真实 embedding 后建议上调到 0.3~0.7）。
         */
        kbAutoSearch: { enabled: true, topK: 5, threshold: 0.0 }
    };

    console.log('[ChatNext.Profile] bpmview 已加载');
})(window);
