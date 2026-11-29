/**
 * chatnext/profiles/page-workbench.js —— OOD 页面设计工作台（`layout:'workbench'`）页面级配置
 *
 * 定位（2026-09-17）：与 `bpm-workbench.js`（流程工具）并列的第七个入口页，形态完全对齐：
 *   · 左栏 = 工具箱 + 工程列表（`rad.ToolBox` 六 Tab：工程列表 / 布局容器 / 表单 / 高级组件 / 图形库 / 移动组件）
 *   · 中栏 = 多 Tab 画板（`RAD.OODDesigner.tabsMain` → `RAD.JSEditor` → `RAD.Designer`）
 *   · 右栏 = chatnext 内核对话（`App.js` 装配，420px）
 *
 * 与 bpm-workbench 的差异（有意为之）：
 *   ① 对话上下文由页面 `PW.pageCtxSnapshot()` 提供（工程 / 当前页 / 组件数 / 脏态 / 选中组件），
 *      而非流程的 `activities/routes`；后端读 `_flowEnv` 的那套（BpmChatScene）暂不参与；
 *   ② `bpm` 插件关闭：其 store 取自 `window.SPA._bpmStore`（OOD 壳全局），本页 SPA 是 OODDesigner 实例，
 *      采集恒空且守卫会误伤；流程上下文改成"不启用"而非"伪造"。
 *   ③ `propertyCard` 关闭：`flow_property_suggest` 是流程属性建议通道，与页面属性表无关；
 *      页面属性编辑仍由 Designer 自带右列属性面板承担。
 *
 * 加载约定（顺序敏感，见 `page-workbench.html`）：
 *   ood 底座 → RAD 编辑器栈 → OODDesigner.js → chatnext 内核依赖链（core → domains → ui → plugins）
 *   → ui/Shell.js → 本文件 → App.js → Boot.js → 页面引导脚本。
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'page-workbench',
        title: 'OOD 页面设计工作台（chatnext 原生）',

        /** 布局变体：由 Shell 消费（`Shell.layout = options.layout || profile.layout || 'chat'`） */
        layout: 'workbench',

        /** 顶栏与对话首屏文案 */
        welcomeTitle: '页面设计工作台',
        welcomeDesc: '左侧选工具与工程文件，中间画板多 Tab 编辑；对当前页面的改动用右侧对话描述即可',
        agentName: '页面设计智能体',

        /**
         * 工作模式：**临时兼容值**（三模式维度已确认废弃，见 bpm-workbench.js 同字段说明）。
         * 待统一场景模型落地后由该模型取代。
         */
        workMode: 'architect',

        /** 工作台无公司主体 / 无配置面板 / 无默认上传端点 */
        companyPicker: false,
        configPanel: false,
        uploadUrl: null,

        /** KB 抽屉由 kb-agent 页承载，工作台右栏不再挤一层 */
        kbEntry: false,

        /** 发送前知识检索（与 bpm-workbench 同口径；本地为测试替身嵌入，生产需上调阈值） */
        kbAutoSearch: { enabled: true, topK: 5, threshold: 0.0 },

        /**
         * 插件开关（内核 `PluginResolver` 唯一启停入口）。
         *   · `designerCard:true`  —— 设计器产出卡（P3 增加 `page` 类型后生效）
         *   · `flowSnapshot:false` —— 流程时间线快照，与页面设计无关
         *   · `bpm:false`          —— 流程上下文守卫/采集（本页无流程 store）
         *   · `bpmView:false`      —— 时间线「BPM 视图」扩展动作，本页无需跳转
         *   · `propertyCard:false` —— 流程属性建议卡（P4 的 page 版本另行启用）
         *   · `humanOps:false`     —— 人工操作码/待办端点（页面设计无需）
         *   · `pageChannel:true`   —— ★ P3：画布通道状态 → 发送上下文（`canvasChannel`/`canvasPage`），
         *                             让 LLM 知道"改页面能不能直接落到画布"；重连仍由既有
         *                             `RAD/RadPageChannelInit.js` 负责，本插件只做状态与兜底
         */
        plugins: { bpm: false, flowSnapshot: false, designerCard: true, propertyCard: false,
                   bpmView: false, humanOps: false, pageChannel: true }
    };

    console.log('[ChatNext.Profile] page-workbench 已加载（layout=workbench）');

    /**
     * ★ 2026-09-26（page-debug 入口可达）：把浏览器端采集脚本挂到本宿主页。
     *
     * 背景：`page-debug` 场景在 ScenePicker 里可达，但闭环缺浏览器侧一段 ——
     *   · `OODPageDebugAgent.js` 全仓无 `<script>` 引入点 → 采集不可达；
     *   · 后端 `PageDebugController./observe/*` 原先不收数据、`/observe/tree` 每次新造 sessionId；
     *   · 执行器 `RuntimeDebugSkillExecutor` 的 dom/错误/事件类工具只登记 `pending_browser_execution`。
     *
     * 为什么放在"页面级 profile"而不是 HTML：① 宿主页 `page-workbench.html` 与 chatnext-base
     * 正在被并行改动，改 HTML 会引入无谓冲突；② profile 本就在宿主页上下文里执行，可安全注入。
     *
     * 语义：**常态只加载、不采集**（零额外请求）；需要调试时访问带 `?pageDebug=1` 的地址，
     * 或在控制台调用 `OODPageDebugCollector.start()`，之后按间隔上报页面结构/可见性/运行时错误。
     */
    (function injectPageDebugCollector() {
        try {
            if (global.OODPageDebugCollector) return;
            if (document.querySelector('script[data-page-debug-collector]')) return;
            var s = document.createElement('script');
            // ★ 带时间戳：静态资源无 Cache-Control（走启发式缓存），实测出现过"浏览器仍在跑旧版采集器
            //   （没有指令轮询）"导致反向通道看起来不工作 → 采集脚本一律取最新。调试工具，代价可接受。
            s.src = '/ood/js/PageDebugCollector.js?t=' + Date.now();
            s.async = true;
            s.setAttribute('data-page-debug-collector', '1');
            s.onerror = function () { console.warn('[PageDebug] 采集脚本加载失败: ' + s.src); };
            document.head.appendChild(s);
        } catch (e) {
            console.warn('[PageDebug] 采集脚本注入异常: ' + e);
        }
    })();
})(window);
