/**
 * chatnext/profiles/dev-agent.js — 软件行业智能体独立入口页配置（Agent Profile）
 *
 * 与 finance-agent.js 共用同一套 chatnext 内核（core/domains/ui/App/Boot），
 * 差异仅在：工作模式（architect）、快捷卡、以及是否启用公司主体/设计器产出卡。
 *
 * 加载约定：在 App.js **之前**引入。
 *
 * @since T6-2 (2026-09-14)
 */
(function (global) {
    'use strict';

    global.CHATNEXT_PROFILE = {
        id: 'dev-agent',
        title: '软件行业智能体 · 执行交互台',
        welcomeTitle: '软件行业智能体 · 执行交互台',

        /** ★ 2026-09-15：AI 回复行的发言人名称（气泡上方显示） */
        agentName: '软件行业智能体',
        welcomeDesc: '选择下方快捷方式，或直接输入你的软件工程任务',

        /**
         * 工作模式：architect —— 决定后端场景集与流程路由
         * （architect 模式下 IntentDispatchScene 的候选集 = 场景 category ∪ 注册表 workMode，见
         *   ListFlowDefinitionsTool.isVisibleFor；另有 architect 未命中兜底 architect-pipeline）。
         *
         * ★ C6(2026-09-16)：**临时兼容值** —— 三模式维度已确认废弃（设计文档 §3.4.6-D3），
         * 本字段当前仍生效（场景可见性 / 管线选择），将随 `WorkMode` 一并移除；**勿新增依赖**。
         */
        workMode: 'architect',

        /**
         * 软件行业快捷卡 —— 两种语义（★ T11(2026-09-16) 起区分）：
         *   · **提示词卡**（有 `text`）：点击即把文案作为输入发送，交给后端意图分发/流程路由；
         *   · **本地动作卡**（有 `action`）：点击**不发消息**，直接打开对应消费面（当前支持 `openKb`
         *     → KbPanel 抽屉；由 `App._runCardAction` 执行，见 `ui/Welcome.js` 的 onPick 第三参）。
         *
         * 知识库两张卡改用本地动作的原因（2026-09-16 入口↔消费对齐审计）：
         *   原文案为自然语言，会被 `knowledge/intent-keyword-route-config.json` 中 bpm-scene(priority=10)
         *   的泛词「流程」抢先命中（"历史流程经验" → bpm-scene）；且知识类流程 workMode=chat
         *   （knowledge-init-pipeline / kb-maintain-pipeline）不在 architect 会话的 LLM 候选集内 →
         *   卡片承诺的知识库消费面与真实落点不一致。改为直接打开知识库抽屉（检索/审核/文档详情），
         *   与「知识库维护 → 候选审核闸门」的实际消费面严格对齐。
         */
        cards: [
            { icon: 'ri-question-answer-line', label: '我要反馈问题', sub: '现象→影响→单号',
              text: '我要反馈一个业务问题。请先向我问清五件事：①哪个模块；②什么现象；③发生时间；④影响范围；'
                  + '⑤是否已尝试过什么。然后复述一遍让我确认。确认后调用 '
                  + 'tools_load(names=["domain_query"])，再调 '
                  + 'domain_query(action="query", domain="dev", skillId="dev.feedback.create", '
                  + 'params={module,title,detail,severity,reporter,reporterDept}) 提交。'
                  + '成功后回复单号与响应时限（红=P0 4 小时、黄=P1 1 个工作日、绿=P2 3 个工作日）；'
                  + '失败就如实报错，不要编造单号。' },
            { icon: 'ri-progress-3-line', label: '我的反馈进度', sub: '状态·处理人·最近进展',
              text: '查我的反馈进度。请调用 tools_load(names=["domain_query"])，再调 '
                  + 'domain_query(action="query", domain="dev", skillId="dev.feedback.mine", '
                  + 'params={reporter,status,limit})，按「单号 / 模块 / 状态 / 处理人 / 最近进展」逐条列出。'
                  + '状态含义：NEW 待受理、TRIAGE 已受理、DOING 处理中、WAIT_USER 待业务确认、'
                  + 'FIXED 已解决、CLOSED 已关闭。所有数字只能取自返回的 rows/summary，禁止编造；'
                  + '没有数据就说明缺口（summary.gaps），不要猜。' },
            { icon: 'ri-book-2-line', label: '已知问题与口径', sub: '这是不是已知问题',
              text: '判断我遇到的问题是不是已知问题/口径问题。先按我描述里的关键词调用 '
                  + 'tools_load(names=["domain_query"])，再调 '
                  + 'domain_query(action="query", domain="dev", skillId="dev.feedback.known", '
                  + 'params={keyword}) 做关键词匹配。命中就给出「症状 / 根因 / 修复 / 状态」；'
                  + '未命中就明确说“未收录，建议提交反馈”（并给出 dev.feedback.create 的提交方式），'
                  + '不要凭空推断。所有内容只能取自返回的 rows/summary。' },
            { icon: 'ri-dashboard-3-line', label: '反馈处理看板', sub: '按模块/状态·超期',
              text: '看反馈处理看板（研发视角）。调用 tools_load(names=["domain_query"])，再调 '
                  + 'domain_query(action="query", domain="dev", skillId="dev.feedback.board", '
                  + 'params={module,status})，输出：①按模块×状态计数；②平均首响时长；'
                  + '③超期未受理清单（单号/模块/等待时长）；④近 30 天趋势；⑤SLA 口径'
                  + '（红=P0 4 小时、黄=P1 1 个工作日、绿=P2 3 个工作日）。'
                  + '所有数字只能取自返回的 rows/summary，禁止编造；无数据要说明缺口。' },
            { icon: 'ri-bug-line', label: '问题排查与修复', sub: '日志 → 源码 → 改码 → 编译 → 验证',
              text: '问题排查：我有一个线上问题需要排查修复。请先读日志取证，再定位源码、修改、编译并在沙箱验证，最后让我验收。' },
            { icon: 'ri-code-box-line', label: '页面/组件构建', sub: '需求 → 页面 .cls',
              text: '页面构建：我要根据需求构建一个页面组件。' },
            { icon: 'ri-git-branch-line', label: 'BPM 流程建模', sub: '流程编排与节点设计',
              text: '流程建模：我要设计一个业务流程（含审批节点与办理人）。' },
            { icon: 'ri-flow-chart', label: '四分离建模', sub: '意图→语义→引擎→生成',
              text: '四分离建模：按四分离方法把需求拆解为可执行的设计产物。' },
            { icon: 'ri-database-2-line', label: '数据库设计', sub: 'ER 建模与建表',
              text: '数据库设计：我要设计数据表结构并生成 ER 图。' },
            { icon: 'ri-node-tree', label: 'UML/模块图', sub: '类图·模块结构',
              text: 'UML 设计：我要生成模块结构图与类图。' },
            { icon: 'ri-code-s-slash-line', label: '代码生成与构建', sub: 'genCode → build 校验',
              domain: 'codeagent', agent: 'generate', operation: 'generate', dataDomain: 'dev',
              text: '代码生成：把当前设计产物生成代码并执行构建校验。' },
            { icon: 'ri-book-read-line', label: '知识库检索', sub: '打开知识库·检索行业/领域知识',
              action: 'openKb', tab: 'search' },
            { icon: 'ri-upload-cloud-line', label: '知识库维护', sub: '候选审核与入库（人工闸门）',
              action: 'openKb', tab: 'review' },
            { icon: 'ri-check-double-line', label: '回写反馈状态', sub: '受理→处理中→已解决·结论回执',
              text: '回写反馈状态：我要把某张反馈单的处理进展登记回系统。请先问清单号，以及要做到哪一步'
                  + '（TRIAGE 已受理 / DOING 处理中 / WAIT_USER 待业务确认 / FIXED 已解决 / CLOSED 关闭）；'
                  + '改为 FIXED 或 CLOSED 时必须给出修复结论。确认后调用 tools_load(names=["domain_query"])，再调 '
                  + 'domain_query(action="query", domain="dev", skillId="dev.feedback.update", '
                  + 'params={id,status,owner,resolution})。成功后复述「单号 / 原状态 → 新状态 / 结论」；'
                  + '失败如实回传原因（如不允许的流转或缺少结论），禁止编造状态。' }
        ],

        /** 软件行业不涉及公司主体（财务专属能力） */
        companyPicker: false,

        /** 无默认上传端点（附件按需由工具链处理） */
        uploadUrl: null,

        /** ★ T6-3：启用设计器产出卡（flow_designer_render → 卡片 → 跳转定位） */
        designerCard: true,

        /** ★ T8：启用 KB 管理入口 */
        kbEntry: true,

        /**
         * ★ T10-6 B3(2026-09-15)：页面级插件开关（通用键名，非 BPM 专用）。
         * 本页 workMode=architect 且含「BPM 流程建模」卡 → **显式开启 bpm 上下文/守卫插件**
         * （插件实现见 /shared/chatnext-base/plugins/bpm/BpmContextAdapter.js）。
         * 未声明的入口页默认**不启用**（见 App#resolvePlugins）。
         *
         * ★ T10-6 B4(2026-09-15)：`flowSnapshot` —— 流程状态快照（跨刷新重建时间线）
         * （插件实现见 /shared/chatnext-base/plugins/flow/FlowSnapshot.js）。
         * 回退：置 false 或 `{enabled:false}` → 不写不读，行为回到"仅实时渲染"。
         *
         * ★ T10-6 B7b(2026-09-16)：内核污染 R3/R4/R6/R10/R14 下沉出的 4 个插件 ——
         *   · `designerCard`（设计器产出卡；本页 `designerCard:true` → 出卡）
         *   · `propertyCard`（属性建议卡；三入口页均出卡，与改造前一致）
         *   · `bpmView`     （时间轴「BPM 视图」扩展动作；三入口页恒在，与改造前一致）
         *   · `humanOps`    （人工操作码分流 + 待办动作端点；三入口页恒生效，与改造前一致）
         */
        plugins: { bpm: true, flowSnapshot: true, designerCard: true, propertyCard: true, bpmView: true, humanOps: true, console: true }
    };

    console.log('[ChatNext.Profile] dev-agent 已加载');
})(window);
