/**
 * chatnext/profiles/form-agent.js — 表单中心入口页配置（Agent Profile）
 *
 * 定位：表单中心（formAgent）的页面级业务配置，与 finance-agent.js 同范式 ——
 *      把「页面级业务配置」从 chatnext 内核中抽出，使同一套内核可装配出表单中心入口页。
 *
 * 加载约定：在 App.js 之前、所有 chatnext ui 脚本之后引入（页面通过 desktop-chat.html?domain=form 装配）。
 *
 * 后端配套：
 *   · FormEntryProfile（entry profile id=form-agent, domainKey=form, page=/form-agent.html）
 *   · ooder-domain-form / ooder-biz-form（表单中心 B/C 包）
 *   · flow-decl/module-build（表单建模流程）
 *
 * @since formAgent 泛化 (2026-10-11)
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'form-agent',
        title: '表单中心 · 建模交互台',
        welcomeTitle: '表单中心 · 建模交互台',
        welcomeDesc: '选择建模模式，或直接描述你要构建的表单',

        /** AI 回复行发言人名称 */
        agentName: '表单中心',

        /** 业务显示名字典（查找时 profile 优先） */
        copy: {
            agentName: {
                'modeling': '表单建模执行体', 'convert': '表单转换执行体'
            },
            sceneName: {
                'module-build': '表单建模(元字段)', 'form-convert': '表单转换对齐'
            }
        },

        /** 工作模式：architect（表单建模/生成属设计构建能力域） */
        workMode: 'architect',

        /** 快捷卡 —— 三建模模式 + 外部导入 */
        cards: [
            { icon: 'ri-layout-4-line', label: '元字段直建', sub: '显式字段 | 直建表单',
              domain: 'form', agent: 'modeling', operation: 'write', dataDomain: 'form',
              sceneId: 'module-build',
              text: '元字段直建：从显式字段/表单 Schema 直接构建表单并生成页面与后端代码。' },
            { icon: 'ri-database-2-line', label: '数据库优先', sub: '已有库表 | 反推建模',
              domain: 'form', agent: 'modeling', operation: 'write', dataDomain: 'form',
              sceneId: 'dbfirst-build',
              text: '数据库优先：从已有库表结构反推实体并生成表单。' },
            { icon: 'ri-window-line', label: '视图优先', sub: '视图描述 | 正向生成',
              domain: 'form', agent: 'modeling', operation: 'write', dataDomain: 'form',
              sceneId: 'viewfirst-build',
              text: '视图优先：从视图描述或原型图正向推导字段与表单。' },
            { icon: 'ri-import-line', label: '外部导入', sub: '外部表单 | 字段对齐',
              domain: 'form', agent: 'convert', operation: 'convert', dataDomain: 'form',
              sceneId: 'form-convert',
              text: '外部导入：从外部系统导入审批表单并做字段对齐。' }
        ],

        /** 场景目录（本入口专属） */
        scenes: [
            { id: 'module-build', desc: '表单建模(元字段)', icon: 'ri-layout-4-line',
              prompt: '元字段直建：从显式字段/表单 Schema 直接构建表单并生成页面与后端代码。' },
            { id: 'dbfirst-build', desc: '数据库优先', icon: 'ri-database-2-line',
              prompt: '数据库优先：从已有库表结构反推实体并生成表单。' },
            { id: 'viewfirst-build', desc: '视图优先', icon: 'ri-window-line',
              prompt: '视图优先：从视图描述或原型图正向推导字段与表单。' },
            { id: 'form-convert', desc: '表单转换对齐', icon: 'ri-import-line',
              prompt: '外部导入：从外部系统导入审批表单并做字段对齐。' }
        ],

        /** 场景选择器白名单 */
        sceneIds: ['module-build', 'dbfirst-build', 'viewfirst-build', 'form-convert'],

        /** 会话列表一级页签白名单（★ 2026-10-19：只保留全部/待办，其余由筛选入口承担） */
        tabIds: ['ALL', 'TODO'],

        /** 无流程设计语义：仅保留流程状态快照（跨刷新重建时间线） */
        plugins: { flowSnapshot: true, designerCard: false, propertyCard: false, bpmView: false, humanOps: false },

        /** 设计器产出卡：表单建模会产出 .cls，可在设计器打开 */
        designerCard: true
    };

    console.log('[ChatNext.Profile] form-agent 已加载');
})(window);
