/**
 * RAD/chatnext/domains.js — **对话域目录（配置）**
 *
 * 定位（★ 2026-10-09「剥离业务污染 R-7」）：
 *   把原先内联在宿主页 `desktop-chat.html` 里的四张表 —— `DOMAIN_TO_PROFILE`（域→profile 映射）、
 *   `SHORT`（域条短名）、`ALIAS`（profile→域键兜底）、`FALLBACK`（离线/接口异常回退）——
 *   抽成**一份配置**。改后宿主页内**不再出现任何业务域名词**（财务/专利/知识/研发…），
 *   而是"读配置 + 通用默认"；域集合的调整不再需要改页面代码。
 *
 * 加载约定：
 *   · 必须在 `desktop-chat.html` 的**域 profile 注入脚本之前**同步加载（同一段解析期，
 *     因为 `map` 决定 `?domain=` → 注入哪个 profile）；
 *   · 本文件**可缺省**：宿主页在缺省时使用通用默认值（仅宿主"通用"由页面自身兜底，
 *     其余域全部来自后端清单 `/api/studio/chat/entries`）⇒ 页面不会因配置缺失而不可用。
 *
 * 数据源优先级（不变）：
 *   ① **后端清单** `/api/studio/chat/entries`（权威：哪些入口/域已登记）；
 *   ② 本配置（映射、短名、别名兜底、离线回退）；
 *   ③ 宿主页通用默认。
 *
 * @since 2026-10-09
 */
(function (global) {
    'use strict';

    global.CHATNEXT_DOMAINS = {
        /** 宿主自身（"通用"）：本页固有，不出现在后端入口清单里 */
        host: { key: 'desktop-chat', label: '通用' },

        /**
         * 域键 → 入口 profile（决定 `?domain=<键>` 注入哪个 `profiles/*.js`）。
         * 新增域：后端登记入口后，在此登记映射即可；未登记的域会退回宿主（通用）。
         */
        map: {
            'desktop-chat': 'desktop-chat',
            'decision': 'data-decision-agent',
            'codeagent': 'codeagent-agent',
            'dev': 'dev-agent',
            'finance': 'finance-agent',
            'patent': 'patent-agent',
            'kb': 'kb-agent',
            'chat': 'chat-agent',
            /* ★ 2026-11-13（课时 07 补拍）：表单中心 —— 后端入口清单里的
               `form-agent | domainKey=form | 表单中心`，此前未登记映射 ⇒ `?domain=form` 被静默
               回落到宿主「通用」，域条上也没有入口。此处补齐域键 → profile。 */
            'form': 'form-agent',
            /* ★ 2026-10-22（A-3）：教育双端 —— 入口由 ooder-biz-edu 的
               EduTeacherEntryProfile / EduStudentEntryProfile 自注册，此处只登记域→profile 映射。 */
            'edu-teacher': 'edu-teacher',
            'edu-student': 'edu-student'
        },

        /**
         * 域条**短名**（仅呈现用：域条位置窄，后端 label 是完整展示名如"财务智能体"）。
         * 未登记的键自动回退用后端 label ⇒ 后端新增域无需改这里。
         */
        short: {
            'desktop-chat': '通用', decision: '决策', codeagent: 'codeAgent', dev: '研发',
            finance: '财务', patent: '专利', kb: '知识', chat: '问答', form: '表单',
            'edu-teacher': '教师', 'edu-student': '学生'
        },

        /**
         * **键兜底表**：`profile → domainKey`。仅当后端**未**给出 `domainKey` 时才用
         * （如运行的是不含该字段的旧 biz jar），避免"旧产物 ⇒ 域按钮凭空消失"。
         * 命中前提是该入口**确在清单里**，故不会把未部署的域显示出来。
         */
        alias: {
            'dev-agent': 'dev', 'codeagent-agent': 'codeagent', 'kb-agent': 'kb',
            'finance-agent': 'finance', 'patent-agent': 'patent',
            'data-decision-agent': 'decision', 'form-agent': 'form'
        },

        /** 离线/接口异常时的回退（保证页面永远可用） */
        fallback: [
            { key: 'desktop-chat', label: '通用' },
            { key: 'decision', label: '决策' },
            { key: 'codeagent', label: 'codeAgent' },
            { key: 'dev', label: '研发' },
            { key: 'finance', label: '财务' },
            { key: 'patent', label: '专利' },
            { key: 'kb', label: '知识' },
            { key: 'form', label: '表单' }
        ],

        /**
         * 域条**展示范围**（★ 业务可调，无需改页面代码）：
         *   · `'all'`（默认）＝ 跨域导航：展示后端清单里的全部域（当前行为）；
         *   · `'self'`       ＝ 域内收敛：只展示**当前域 + 宿主"通用"**
         *     —— 适用于"本入口不想让用户看到别的业务域"的场景（如 codeAgent 入口只看自己）。
         */
        barScope: 'all',

        /**
         * ★ 2026-11-01（丰通外网收敛）：域条**白名单**。
         *   · 非空数组 ⇒ 域条只展示这些域键（宿主"通用"也不再出现，仅可通过 URL 直达）；
         *   · 空数组 / 缺省 ⇒ 不限制（完全沿用 {@link barScope} 语义）。
         *   当前口径：生产外网只保留「研发 / 决策 / 表单 / 财务」四个域，其余（codeAgent/专利/
         *   知识/问答/教师/学生）一律不上域条。
         *   ★ 2026-11-13 加入 `form`（表单中心）：课时 07 库表路线的 `dbfirst-build` 挂在该域下，
         *   此前域条无入口 ⇒ 该课无法补拍。
         */
        barAllow: ['dev', 'decision', 'form', 'finance']
    };
})(window);
