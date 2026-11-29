/**
 * chatnext/profiles/codeagent-workbench.js —— **codeAgent 工程工作台**（`layout:'workbench'`）
 *
 * 定位（2026-09-29）：codeAgent 的**独立 chatnext 工作台**（与 finance-agent 同为独立入口页，
 * 形态对齐 bpm-workbench / code-workbench / page-workbench 的三栏工作台）：
 *   · 左栏 = 工程与源码（VFS 工程列表/打开 + 实时源码树 + 工程内检索；页面自绘 DOM）
 *   · 中栏 = 源码编辑与执行输出（读/改/保存 + 编译/打包/部署/运行/发布结果）
 *   · 右栏 = chatnext 内核对话（App：会话列表/历史回读/时间轴/产出卡）
 *
 * 三块能力与后端接线（全部真实端点，无 mock）：
 *   ① **VFS 工程管理**（沿用旧 nlp-chat 的 RAD 面）：`GET /admin/getProjectList`、
 *      `GET /RAD/openProject?projectName=` —— 打开后由内核旁路把工程绑给 codeAgent；
 *      工作台再补一次 **FS 工程根** 绑定：`POST /api/codeagent/project`（编译/打包真正消费的路径）。
 *   ② **工程化可视化源码管理**：`/api/codeagent/fs/{tree,read,write,search}`（作用域=当前绑定工程根，
 *      越界拒绝；写默认 `.oodbak` 备份）；编译反馈 `/api/codeagent/compile`。
 *   ③ **沙箱 harness 环境**：`GET /api/codeagent/sandbox/status`（能不能用/缺什么）、
 *      `POST /api/codeagent/sandbox/provision`（按步骤构建）；工程动作 `package/deploy/run/release`。
 *
 * 插件开关与 `code-workbench.js` 同口径（本页不加载 ood 底座/BPM 栈，故全部关闭、且不放插件脚本）。
 *
 * 加载约定（顺序敏感，见 `codeagent-workbench.html`）：
 *   主题内联 → chatnext 依赖链（core → domains → ui）→ **本文件** → App.js → Boot.js → 页面引导。
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        /** ★ 必须与后端 `EntryProfiles.CODEAGENT_WORKBENCH` 一字不差（否则 entryProfile 被静默丢弃） */
        id: 'codeagent-workbench',
        title: 'codeAgent 工程工作台',

        /** 布局变体：由 Shell 消费（`Shell.layout = options.layout || profile.layout || 'chat'`） */
        layout: 'workbench',

        welcomeTitle: 'codeAgent 工程工作台',
        welcomeDesc: '左栏选工程/浏览源码，中栏改码与执行，右栏对话驱动：编译 → 打包 → 部署 → 运行 → 发布；'
            + '沙箱环境可在中栏一键检测与构建（harness）。',
        agentName: 'codeAgent',

        /** 工作模式：临时兼容值（设计域入口，允许起设计管线） */
        workMode: 'architect',

        /** 工作台壳：无公司主体选择 / 无配置面板 / 无默认上传端点 */
        companyPicker: false,
        configPanel: false,
        uploadUrl: null,

        /** 产出物卡：对话里的 `.cls`/源码产出可在右栏打开（与 codeagent-agent 一致） */
        designerCard: true,

        /** KB 抽屉由 kb-agent 页承载，本页不挤一层 */
        kbEntry: false,

        /** 插件开关（kernal `PluginResolver` 唯一启停入口）—— 本页不加载插件脚本，全部关闭 */
        plugins: {
            bpm: false,
            flowSnapshot: false,
            designerCard: false,
            propertyCard: false,
            bpmView: false,
            humanOps: false
        }
    };

    console.log('[ChatNext.Profile] codeagent-workbench 已加载');
})(window);
