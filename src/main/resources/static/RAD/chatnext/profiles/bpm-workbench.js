/**
 * chatnext/profiles/bpm-workbench.js — BPM 流程工作台（`layout:'workbench'`）页面级配置
 *
 * 定位（★ M-2(2026-09-16)，依据设计文档 §3.4.7「立项：chatnext 原生 BPM 工作台」）：
 *   与 chat-agent / dev-agent / finance-agent / kb-agent 并列的**第六个入口页**，但布局形态不同：
 *   前五者是「对话为主」（`Shell` 默认 `layout:'chat'`），本页是**画布为主**
 *   （`layout:'workbench'`：左=流程树 | 中=画布 | 右=对话，对齐 §3.4.0-A 的目标形态）。
 *
 * 与其它入口页的关键差异（有意为之）：
 *   ① **布局不同**：前五者是「对话为主」（`Shell` 默认 `layout:'chat'`），本页是**画布为主**
 *      （`layout:'workbench'`：左=流程树 | 中=画布 | 右=对话，对齐 §3.4.0-A 的目标形态）。
 *   ② **对话走 chatnext 内核**（★ M-3(2026-09-16)）：本页装配 `App.js`（11 域 + 插件链 + 两条独立 SSE +
 *      会话列表/历史回读 + 20+ 部件），**不再使用 `MiniChat`**（MiniChat 只是"最小内嵌对话"，
 *      缺 11 域/插件链/会话历史/时间轴）。内核经 `Shell` 的 workbench 变体把对话核心区装配进右栏
 *      （该变体内联了与默认布局**同一个** `CHAT_CORE_HTML` 常量 → 锚点同名，App 无需按布局分支）。
 *   ③ **不引 OOD 壳**：本页只有画布引擎需要 ood 底座，故只按 §3.4.7.6 实测的**最小集**
 *      （6 JS + 4 CSS）内联加载，不引 `OODShell` / `RAD.ftl` 的任何页面级模块。
 *
 * 加载约定（顺序敏感，见 `bpm-workbench.html`）：
 *   ood 底座最小集（ood.js → Event.js → CSS.js → Dom.js → UI.js → UI/BPMCanvas.js）
 *   → chatnext 内核依赖链（core → domains → ui → plugins；EventTypes 必须最先）
 *   → ui/Shell.js → 本文件 → App.js → Boot.js → 页面引导脚本。
 *
 * @since M-2 (2026-09-16)，M-3 起改用内核装配
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'bpm-workbench',
        title: 'BPM 流程工作台（chatnext 原生）',

        /** ★ M-2：布局变体 —— 由 Shell 消费（`Shell.layout = options.layout || profile.layout || 'chat'`） */
        layout: 'workbench',

        /** 顶栏与对话首屏文案 */
        welcomeTitle: '流程工作台',
        welcomeDesc: '左侧选流程，中间改画布；对当前流程的改动用右侧对话描述即可（上下文自动绑定当前流程）',
        agentName: '流程智能体',

        /**
         * ★ 2026-09-17 用户口径（快捷卡片内容整理）：本页必须给**流程编排**入口。
         * 根因：此前未注入 `cards` ⇒ `Welcome` 回退到 `DEFAULT_CARDS`（财务 10 张：资金日报/报销直付/
         *   税务雷达…），与"流程工作台"语义完全无关；且 10 张卡在 420px 右栏按 3 列渲染（每列 ~125px）
         *   换行挤成一团、第三行被视口裁掉。
         * 现改为 **6 张 BPM 卡（2 列 × 3 行）**，文案逐条对齐 `BpmChatScene.BPM_TOOL_WHITELIST` 的真实能力
         *   （create_activity/create_route/update_activity/list_roles|get_users_by_role/validate_process/deploy_process），
         *   避免"卡片点了但后端没有对应工具"的假入口。
         */
        cards: [
            { icon: 'ri-add-box-line', label: '新建流程', sub: '开始→审批→结束',
              text: '新建流程：帮我新建一个请假审批流程，包含开始、主管审批、结束三个节点，并落库保存。' },
            { icon: 'ri-layout-grid-line', label: '增加审批节点', sub: '在流程中插入活动',
              text: '增加审批节点：在当前流程的主管审批之后增加一个「HR备案」审批节点。' },
            { icon: 'ri-git-branch-line', label: '增加条件路由', sub: '节点间按条件流转',
              text: '增加条件路由：在当前流程的两个节点之间增加一条带条件的路由。' },
            { icon: 'ri-user-settings-line', label: '设置办理人', sub: '指定节点办理人',
              text: '设置办理人：先列出可用角色与人员，再把主管审批节点的办理人设置为 user1。' },
            { icon: 'ri-checkbox-circle-line', label: '校验流程', sub: '节点/路由完整性检查',
              text: '校验流程：检查当前流程的节点与路由是否完整，有无孤立节点或缺失的路由。' },
            { icon: 'ri-upload-cloud-2-line', label: '发布流程', sub: '校验通过后落库',
              text: '发布流程：校验通过后，把当前流程发布（落库）为流程定义。' }
        ],

        /**
         * 工作模式：**临时兼容值**。
         * 说明：三模式维度已确认废弃（统一工具装载 + 统一意图分发），但后端 `StudioChatSseController`
         *   目前仍以 `workMode` 入参（缺省即 ARCHITECT）。此处显式给出而非依赖 MiniChat 的内部缺省，
         *   以免缺省值变动时行为漂移；待统一场景模型落地后由该模型取代，本字段随 `WorkMode` 一并移除。
         */
        workMode: 'architect',

        /** 工作台无公司主体 / 无配置面板 / 无默认上传端点（对齐 bpmview.js 口径） */
        companyPicker: false,
        configPanel: false,
        uploadUrl: null,

        /** KB 抽屉不属于工作台（知识侧栏由 kb-agent 页承载），避免右栏再挤一层 */
        kbEntry: false,

        /**
         * 发送前知识检索（POST /api/v1/knowledge/search → `context.kbReferences` / `kbHitLogId`）。
         * ★ T11(2026-09-16) 已生效：内核 `App` 发送链已上收该能力（原文"只有 MiniChat 消费、本页暂不生效"
         *   已失效）—— 发送前 POST /api/v1/knowledge/search，命中以 `context.kbReferences` /
         *   `context.kbHitLogId` 随请求下发（与 MiniChat 同形同键），并在对话内显示「知识引用」行；
         *   失败/为空不阻断发送且显式提示。
         * 阈值口径沿用 bpmview.js / kb-agent.js：本地为**测试替身嵌入**（score≈0.02~0.05），
         * threshold=0.0 表示不过滤、按相似度排序取 topK；**生产**接入真实 embedding 后必须上调（建议 0.3~0.7）。
         */
        kbAutoSearch: { enabled: true, topK: 5, threshold: 0.0 },

        /**
         * ★ M-3：插件开关（内核 `PluginResolver` 唯一启停入口）。
         * 工作台是"画布为主 + 就地在对话里改流程"，故：
         *   · `flowSnapshot:true`  —— 刷新后由 `flowData` 重建时间线（本页有时间轴，必须开）
         *   · `designerCard:true`  —— 设计器产出卡（对话内出卡，属工作台主场景）
         *   · `propertyCard:true`  —— 属性建议卡 → 点「应用」拼指令（与属性编辑链协同，M-8 主场景）
         *   · `humanOps:true`      —— 人工操作码/待办端点（流程含人工节点，确认条需要）
         *   · `bpm:false`          —— 流程上下文守卫/采集插件：其 store 取自 `window.SPA._bpmStore`（OOD 壳全局），
         *                             本页无 SPA → 采集恒空；且其 architect 守卫会误伤本页。**上下文改由页面
         *                             经 `options.context()` 下发**（内核 M-3 已上收该能力）
         *   · `bpmView:false`      —— 时间轴「BPM 视图」扩展动作指向 `bpmview.html`（旧深链壳）；本页已在
         *                             工作台内，无需该跳转；M-9 深链壳改指新页后再评估是否开启
         */
        plugins: { bpm: false, flowSnapshot: true, designerCard: true, propertyCard: true,
                   bpmView: false, humanOps: true }
    };

    console.log('[ChatNext.Profile] bpm-workbench 已加载（layout=workbench）');
})(window);
