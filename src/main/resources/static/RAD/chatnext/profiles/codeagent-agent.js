/**
 * chatnext/profiles/codeagent-agent.js — codeAgent（代码智能体）独立入口页配置（Agent Profile）
 *
 * ★ 2026-09-19 新增。与 finance/chat/dev 入口页**共用同一套 chatnext 内核**
 * （core / domains / ui / App / Boot），差异仅在：入口 id、快捷卡、是否启用产出卡等。
 *
 * 定位（桌面端配套）：
 *   · 桌面端左栏浏览器**全屏加载本页** → 即 chatnext 标准结构「左历史对话（ConvoList）+ nlp-chat」；
 *   · 本页 `designerCard: true` → 产出物（artifact）出「产出卡」，其跳转 URL 在桌面端
 *     由 JCEF 的 popup 拦截路由到**右栏工作区标签**（而不是系统浏览器）。
 *
 * 加载约定：在 App.js **之前**引入。
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        /** ★ 入口 profile 权威键（与后端 EntryProfiles.CODEAGENT_AGENT 必须一字不差） */
        id: 'codeagent-agent',
        title: 'codeAgent · 代码智能体工作台',
        welcomeTitle: 'codeAgent · 代码智能体工作台',

        /** AI 回复行的发言人名称（profile 级默认；A2A 执行体名见下方 copy.agentName） */
        agentName: 'codeAgent',

        /**
         * ★ 2026-10-14（Phase 6：6 卡对齐）：**业务显示名字典**（对齐 finance-agent 的 `copy.agentName`）。
         *
         * <p>键 = **能力段**（`Copy.agentName(agentId)` 内部 `split('.').pop()` 后按段查，见
         * `shared/chatnext-base/core/Copy.js`）—— 即 `codeagent.build` → 查 `build`。
         * 与后端 6 执行体（B 侧 `agents.yaml` 的 `name`）**同名同源**，供 A2A 气泡/台账行显示"谁在回答"。</p>
         */
        copy: {
            agentName: {
                template: '模板台执行体',
                generate: '生成执行体',
                build: '构建执行体',
                deploy: '跑测执行体',
                governance: '工程治理执行体',
                knowledge: '工程知识执行体',
                metrics: '研发指标执行体'
            }
        },

        welcomeDesc: '描述你要生成/改造的代码或要扩展的接口，codeAgent 会编排生成、构建与部署；产出物可直接在右侧工作区打开',

        /**
         * 工作模式（临时兼容值）：architect —— 决定后端场景集与流程路由。
         * 后端 EntryProfiles 将本入口登记在 DESIGN_ENTRIES → 会反推出同一个值。
         */
        workMode: 'architect',

        /**
         * codeAgent 快捷卡 —— ★ 2026-10-14（Phase 6）：**与后端 6 个能力域执行体 1:1 对齐**。
         *
         * <p>`capability` = 该卡对应的执行体 agentId（= `<namespace>.<capability>`），对齐 finance 卡的
         * `sceneId` 锚点角色（纯**声明性锚点**：`ui/Welcome.js` 仅消费 `{icon,label,sub,text}`）。
         * 卡片集合 == B 侧 `agents.yaml` 的 6 执行体 == B/C 收敛后的 6 能力域（见方案 §3.1/§3.6）。</p>
         *
         * <p>两种语义：提示词卡（有 `text`）点击即作为输入发送；本地动作卡（有 `action`）不发消息、直接开本地消费面。</p>
         */
        cards: [
            // generate —— 生成执行体
            { icon: 'ri-code-s-slash-line', label: '代码生成', sub: '需求 → 代码 → 落盘',
              domain: 'codeagent', agent: 'generate', operation: 'generate', dataDomain: 'dev',
              capability: 'codeagent.generate',
              text: '代码生成：把当前需求/设计产物生成代码并落盘。' },
            // build —— 构建执行体
            { icon: 'ri-bug-line', label: '构建校验', sub: '编译诊断 → 结构化错误',
              domain: 'codeagent', agent: 'build', operation: 'build', dataDomain: 'dev',
              capability: 'codeagent.build',
              text: '代码校验：编译当前工程并回传结构化诊断。' },
            // deploy —— 跑测执行体
            { icon: 'ri-terminal-box-line', label: '沙箱联调', sub: '编译 → 部署 → 运行验证',
              domain: 'codeagent', agent: 'deploy', operation: 'deploy', dataDomain: 'dev',
              capability: 'codeagent.deploy',
              text: '沙箱联调：在沙箱中完成编译、部署与端到端验证，并回传结果。' },
            // governance —— 工程治理执行体
            { icon: 'ri-git-branch-line', label: '工程治理', sub: '基线 → 发布 → 回滚/同步',
              domain: 'codeagent', agent: 'governance', operation: 'write', dataDomain: 'dev',
              capability: 'codeagent.governance',
              text: '工程治理：建立工程基线并完成发布、回滚或 FS↔VFS 同步。' },
            // knowledge —— 工程知识执行体
            { icon: 'ri-file-code-line', label: '看现有实现', sub: '定位类与方法',
              domain: 'codeagent', agent: 'knowledge', operation: 'query', dataDomain: 'dev',
              capability: 'codeagent.knowledge',
              text: '代码检索：帮我定位这个功能当前的实现位置与关键类/方法。' },
            // template —— 模板台执行体
            { icon: 'ri-file-excel-2-line', label: '模板管理', sub: '模板列表 → 编辑 → 缓存',
              domain: 'codeagent', agent: 'template', operation: 'write', dataDomain: 'dev',
              capability: 'codeagent.template',
              text: '模板管理：列出/查看/保存 D2C 模板。' }
        ],

        /** 无公司主体选择（财务专属能力） */
        companyPicker: false,

        /** 无默认上传端点（附件由工具链按需处理） */
        uploadUrl: null,

        /** ★ 启用产出物卡（artifact → 卡片 → 跳转；桌面端路由到右栏工作区） */
        designerCard: true,

        /** 知识库抽屉走右栏 kb-agent 标签，不在本页内开抽屉 */
        kbEntry: false,

        /** 页面级插件开关：codeAgent 关注产出物与属性建议；BPM 相关插件不启用 */
        plugins: { bpm: false, flowSnapshot: false, designerCard: true, propertyCard: true, bpmView: false, humanOps: false, console: true }
    };

    console.log('[ChatNext.Profile] codeagent-agent 已加载');
})(window);
