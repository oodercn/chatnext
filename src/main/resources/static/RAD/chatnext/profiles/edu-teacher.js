/**
 * chatnext/profiles/edu-teacher.js — 教师端入口配置（Agent Profile）
 *
 * ★ 2026-10-22（A-3）：**A 层只保留结构性配置**。
 *   业务卡片 / 场景 / 欢迎文案 / 执行体展示名由 B 领域包
 *   `ooder-domain-edu/src/main/resources/chatnext/profile-decl/edu-teacher.json` 持有；
 *   宿主页在 App.js 之前同步加载 `/api/studio/chat/profile.js?profile=edu-teacher`
 *   覆盖到 `window.CHATNEXT_PROFILE`。B 声明缺失时页面仍可启动（fail-closed）。
 *
 * 入口：`desktop-chat.html?domain=edu-teacher`（入口清单由 ooder-biz-edu 的
 *   EduTeacherEntryProfile 自注册，页面路径与域键不在前端硬编码）。
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'edu-teacher',

        layout: 'chat',
        chatPane: true,

        /** 教学业务侧（与 finance-agent 同口径；场景可见性由 B 声明裁剪）。 */
        workMode: 'business',

        /** 会话列表一级页签白名单（页面结构，非业务数据）。 */
        tabIds: ['ALL', 'TODO'],

        /** 教师端无公司主体选择 / 无财务配置面板 / 无默认上传端点。 */
        companyPicker: false,
        configPanel: false,
        uploadUrl: null,

        /** 设计器产出卡（软件行业用；教师端不启用）。 */
        designerCard: false,

        /** KB 管理入口（知识库列表 / 文档详情 / 检索抽屉）。 */
        kbEntry: true,

        /** 教学业务会跑流程事件（作业批改/考勤核对）⇒ 启用流程快照与人机门。 */
        plugins: { flowSnapshot: true, designerCard: false, propertyCard: true, bpmView: true, humanOps: true }
    };

    console.log('[ChatNext.Profile] edu-teacher 已加载（结构配置；业务数据由 B 声明覆盖）');
})(window);
