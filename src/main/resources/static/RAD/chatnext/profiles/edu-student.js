/**
 * chatnext/profiles/edu-student.js — 学生端入口配置（Agent Profile）
 *
 * ★ 2026-10-22（A-3）：**A 层只保留结构性配置**。
 *   业务卡片 / 场景 / 欢迎文案由 B 领域包
 *   `ooder-domain-edu/src/main/resources/chatnext/profile-decl/edu-student.json` 持有；
 *   宿主页在 App.js 之前同步加载 `/api/studio/chat/profile.js?profile=edu-student`
 *   覆盖到 `window.CHATNEXT_PROFILE`。B 声明缺失时页面仍可启动（fail-closed）。
 *
 * 入口：`desktop-chat.html?domain=edu-student`（入口清单由 ooder-biz-edu 的
 *   EduStudentEntryProfile 自注册，页面路径与域键不在前端硬编码）。
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'edu-student',

        layout: 'chat',
        chatPane: true,

        /** 学生事务（作业/考勤）走业务口径；学生不可见设计/构建场景（B 声明 sceneIds 已收窄）。 */
        workMode: 'business',

        tabIds: ['ALL', 'TODO'],

        /** 学生端无公司主体选择 / 无配置面板 / 无默认上传端点。 */
        companyPicker: false,
        configPanel: false,
        uploadUrl: null,

        designerCard: false,

        kbEntry: true,

        plugins: { flowSnapshot: true, designerCard: false, propertyCard: true, bpmView: true, humanOps: true }
    };

    console.log('[ChatNext.Profile] edu-student 已加载（结构配置；业务数据由 B 声明覆盖）');
})(window);
