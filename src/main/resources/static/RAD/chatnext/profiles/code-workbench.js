/**
 * chatnext/profiles/code-workbench.js —— CODE 模板工作台（`layout:'workbench'`）页面级配置
 *
 * 定位（2026-09-29）：与 `bpm-workbench.js` / `page-workbench.js` 并列的设计域入口页，形态对齐：
 *   · 左栏 = 模板清单（搜索 + dsmType 过滤 + 列表；页面自绘，不依赖 ood/BPM 栈）
 *   · 中栏 = 模板详情（元数据 chips + FTL 源码只读视图）
 *   · 右栏 = chatnext 内核对话（`App.js` 装配）
 *
 * 能力接线（后端 `CodeTemplateChatScene` + `CodeTemplateCapability`，entryProfile=code-workbench
 * 时 matchScore=2.0 直达）：
 *   template_list / template_categories / template_get / template_save / template_delete /
 *   workspace_code_read / template_code_diff —— 全部经 CapabilityFunction 真实执行，无 mock。
 *
 * 与 bpm-workbench / page-workbench 的差异（有意为之）：
 *   ① 本页**不加载 ood 底座与 RAD 编辑器栈**（无画布引擎依赖），模板清单/详情为页面自绘 DOM；
 *      左栏复用 Shell 工作台骨架的 `#rad-bpmview-leftPanel-wb` 宿主槽位（App start 后由页面替换内容）。
 *   ② `bpm`/`pageChannel` 等插件全部关闭：本页无 BPM store、无 `/ws/bpm/page/channel` 通道；
 *      模板的"变更续读"由对话工具 `workspace_code_read` + `template_code_diff` 承担（不走画布通道）。
 *   ③ `designerCard:false`：产出物横幅（ArtifactBar）已覆盖模板内容展示，无需设计器产出卡。
 *
 * 加载约定（顺序敏感，见 `code-workbench.html`）：
 *   主题内联 → chatnext 内核依赖链（core → domains → ui）→ 本文件 → App.js → Boot.js → 页面引导脚本。
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'code-workbench',
        title: 'CODE 模板工作台（chatnext 原生）',

        /** 布局变体：由 Shell 消费（`Shell.layout = options.layout || profile.layout || 'chat'`） */
        layout: 'workbench',

        /** 顶栏与对话首屏文案 */
        welcomeTitle: '代码模板工作台',
        welcomeDesc: '左栏选模板，中栏看 FTL 源码；对话可列模板/读模板/读工作区代码/比对/回写（写操作需在对话中确认）',
        agentName: '代码模板助手',

        /** 工作模式：临时兼容值（与 bpm-workbench.js 同字段说明一致） */
        workMode: 'architect',

        /** 工作台无公司主体 / 无配置面板 / 无默认上传端点 */
        companyPicker: false,
        configPanel: false,
        uploadUrl: null,

        /** KB 抽屉由 kb-agent 页承载，本页不挤一层 */
        kbEntry: false,

        /** 发送前知识检索（与 bpm-workbench 同口径；本地为测试替身嵌入，生产需上调阈值） */
        kbAutoSearch: { enabled: true, topK: 5, threshold: 0.0 },

        /**
         * 插件开关（内核 `PluginResolver` 唯一启停入口）——本页**全部关闭**且**不加载插件脚本**：
         *   · `bpm:false`          —— 流程上下文守卫/采集（本页无 window.SPA._bpmStore）
         *   · `flowSnapshot:false` —— 流程时间线快照，与模板维护无关
         *   · `designerCard:false` —— 设计器产出卡（模板内容展示由页面详情面板 + ArtifactBar 承担）
         *   · `propertyCard:false` —— 流程属性建议卡，与模板无关
         *   · `bpmView:false`      —— 时间线「BPM 视图」跳转，本页无需
         *   · `humanOps:false`     —— 人工操作码/待办端点，本页无需
         *   · `pageChannel:false`  —— 画布通道状态（本页无 `/ws/bpm/page/channel`）
         */
        plugins: { bpm: false, flowSnapshot: false, designerCard: false, propertyCard: false,
                   bpmView: false, humanOps: false, pageChannel: false }
    };

    console.log('[ChatNext.Profile] code-workbench 已加载（layout=workbench）');
})(window);
