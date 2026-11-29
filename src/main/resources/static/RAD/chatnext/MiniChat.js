/**
 * chatnext/MiniChat.js — 最小内嵌对话（★ T7-3 bpmview 独立页右侧抽屉）
 *
 * 定位：把一个**最小可用对话**嵌进宿主页面的任意容器（bpmview 抽屉），
 *      复用 chatnext 新架构的既有部件，**不新建平行实现**、不引用旧 `NlpChatInline*.js`。
 *
 * 复用清单（均为既有文件，零改动）：
 *   core/Transport.js        —— 流会话（GET EventSource / POST fetch-stream，参数字符串 >1000 走 POST）
 *   core/Bus.js              —— 事件分发（subscribe 只读消费，域插件路径留给完整工作台）
 *   core/EventStore.js       —— 事件账本（跟踪当前流程实例，供确认提交兜底）
 *   core/EventTreeResolver.js—— 事件 → 树节点（与 App 同一条链：resolver.apply(store, type, d)）
 *   core/StreamChannel.js    —— 流式批量落 DOM（token/thinking 分道 + 背压）
 *   core/HumanStore.js       —— 人工确认状态机
 *   core/EventTypes.js       —— 事件类型注册表（订阅清单唯一来源，不臆造事件名）
 *   domains/HumanDomain.js   —— 确认入口归一（human_confirm / guard_escalation）
 *   ui/MessageList.js        —— 消息流渲染
 *   ui/Composer.js           —— 输入区（发送 / 停止 / Enter 发送 / ↑↓ 历史）
 *   ui/ConfirmBar.js         —— 人机确认条
 *
 * 与 App.js 的差异（有意为之，故不直接复用 App）：
 *   - 无侧栏 / 事件时间轴 / 任务面板 / 模型选择 / 欢迎卡等页面级模块（抽屉宽度有限）；
 *   - 不做会话列表与历史回读（conversationId 由宿主传入或本地生成）；
 *   - 上下文（BPM 流程）由宿主经 `options.context()` **每次发送时**提供并随 ChatRequest 提交。
 *
 * 对外 API（★ 命名固定，勿改）：
 *   MiniChat.init(options)   options = { mount, profile, context, conversationId, onEvent }
 *       · mount         HTMLElement  必填，对话渲染容器
 *       · profile       Object|null  取自 window.CHATNEXT_PROFILE（workMode/agentName/uploadUrl）
 *       · context       function()->Object  形如 {bpmProcessId, bpmProcessName}；**每次发送重新调用**
 *       · conversationId String|null 缺省本地生成（`mini_<ts>`）
 *       · onEvent       function(type, data)|null  每条已消费事件回调（宿主据此判定画布刷新）
 *   MiniChat.destroy()       关闭流 + 卸载 DOM（**抽屉折叠时勿调用**，否则丢历史）
 *   MiniChat.isReady()       是否已就绪
 *   MiniChat.send(text)      发送一条消息（等价于输入区回车）
 *   MiniChat.appendNotice(text)  在消息流追加一条系统提示（info 行，纯文本）
 *
 * @since T7-3 (2026-09-15)
 */
(function (global) {
    'use strict';

    var CN = global.ChatNext = global.ChatNext || {};

    /** 场景：与 App.js 同口径（intent-dispatch）—— 后端据此走意图分发链 */
    var SCENE_ID = 'intent-dispatch';
    /** 缺省工作模式（profile.workMode 优先） */
    var DEFAULT_WORK_MODE = 'architect';
    /** 缺省设计强度（无强度选择器：与 App 默认 flash 一致，HumanStore 自动放行语义同源） */
    var DEFAULT_INTENSITY = 'flash';
    /** 需走 /human-op 的「特殊操作」操作码（对齐 App._isSpecialOp，端点由后端工具显式拒绝口径决定） */
    var SPECIAL_OPS = ['SPECIAL_SEND', 'WITHDRAW', 'RETURN', 'DELEGATE_H2A', 'DELEGATE_H2H', 'DELEGATE_H2T',
        'APPROVE', 'INTERVENE_EXCEPTION', 'ROUTE_TO'];

    /** 会话级状态（单例：一个宿主页面同时只挂一份 MiniChat） */
    var S = null;

    /* ================= 工具 ================= */

    function log(level, msg) {
        var c = global.console || {};
        try { (c[level] || c.log || function () { })('[ChatNext.MiniChat] ' + msg); } catch (e) { /* ignore */ }
    }

    /** chat base（对齐 App.js 的 BpmApiUrls 取值方式；未加载该脚本时回落固定路径） */
    function chatBase() {
        var b = global.BpmApiUrls && global.BpmApiUrls.STUDIO && global.BpmApiUrls.STUDIO.CHAT_BASE;
        return (global.SPA && global.SPA.contextPath ? global.SPA.contextPath : '') + (b || '/api/studio/chat');
    }

    /**
     * 当前流程实例ID（事件账本兜底：确认载荷常缺 processInstId，对齐 App.js#L195 取法）。
     * EventTreeResolver 的 process 节点 id 形如 `process:<processInstId>`，节点 data 里**不含** pid，
     * 故从 id 解析（不臆造字段）。
     */
    function currentPid() {
        try {
            var n = S && S.store ? S.store.latestByKind('process') : null;
            if (!n || !n.id) return '';
            var id = String(n.id);
            return id.indexOf('process:') === 0 ? id.slice('process:'.length) : '';
        } catch (e) { return ''; }
    }

    /* ================= DOM ================= */

    var TEMPLATE =
        '<div class="rad-chat-layout">' +
          '<div class="rad-chat-messages"></div>' +
          '<div class="rad-chat-confirm-bar" style="display:none;"></div>' +
          '<div class="rad-chat-input-block">' +
            '<div class="rad-chat-input-container">' +
              '<div class="rad-chat-textarea-wrap">' +
                '<textarea class="rad-chat-textarea" rows="1" placeholder="描述要对流程做的改动，回车发送"></textarea>' +
              '</div>' +
              '<div class="rad-chat-action-bar">' +
                '<div class="rad-chat-actions-left"></div>' +
                '<div class="rad-chat-actions-right">' +
                  '<button class="rad-chat-action-btn rad-chat-stop-btn" data-action="stop" title="停止" style="display:none;"><i class="ri-stop-circle-line"></i></button>' +
                  '<button class="rad-chat-send-btn" data-action="send" title="发送"><i class="ri-arrow-up-line"></i></button>' +
                '</div>' +
              '</div>' +
            '</div>' +
          '</div>' +
        '</div>';

    /* ================= API ================= */

    var MiniChat = {};

    /**
     * 初始化（在给定容器内渲染最小对话）。
     * ★ 幂等：已初始化则忽略（避免重复 init 冲掉历史；需重置请先 destroy()）。
     */
    MiniChat.init = function (options) {
        options = options || {};
        var mount = options.mount;
        if (!mount || !mount.appendChild) {
            log('error', 'init 失败：缺少 mount 容器');
            return MiniChat;
        }
        if (S && S.ready) {
            log('warn', '已初始化，忽略重复 init（如需重置请先 destroy）');
            return MiniChat;
        }

        var profile = options.profile || global.CHATNEXT_PROFILE || {};
        var conversationId = options.conversationId || ('mini_' + Date.now());

        var wrap = document.createElement('div');
        wrap.className = 'cn-mini';
        // 抽屉内铺满容器；滚动交给 .rad-chat-messages（旧 CSS 已定义 flex/overflow）
        wrap.style.cssText = 'display:flex;flex-direction:column;height:100%;min-height:0;';
        wrap.innerHTML = TEMPLATE;
        mount.appendChild(wrap);

        S = {
            ready: false,
            options: options,
            profile: profile,
            mount: mount,
            wrap: wrap,
            conversationId: conversationId,
            sessionId: conversationId,
            busy: false,
            intensity: DEFAULT_INTENSITY,
            toolCount: {}
        };
        S.el = {
            messages: wrap.querySelector('.rad-chat-messages'),
            confirmBar: wrap.querySelector('.rad-chat-confirm-bar'),
            textarea: wrap.querySelector('.rad-chat-textarea'),
            sendBtn: wrap.querySelector('.rad-chat-send-btn'),
            stopBtn: wrap.querySelector('.rad-chat-stop-btn')
        };

        // --- 组件装配 ---
        S.messages = new CN.MessageList(S.el.messages, {
            convoId: function () { return S ? S.conversationId : ''; },
            agentName: profile.agentName,
            // 重新生成 = 复用最后一条用户消息重发（对齐 App.js 的 onRegenerate）
            onRegenerate: function () {
                var last = S.messages.lastUserText();
                if (!last) { log('warn', '重新生成：未找到上一条用户消息'); return; }
                MiniChat.send(last);
            }
        });

        // Composer 需要一个「壳」（el + qa）；这里只喂它真正用到的节点（零改动复用）
        var shell = {
            el: { textarea: S.el.textarea, sendBtn: S.el.sendBtn, stopBtn: S.el.stopBtn },
            qa: function (sel) { return Array.prototype.slice.call(wrap.querySelectorAll(sel)); }
        };
        S.composer = new CN.Composer(shell, {
            onSend: function (text, intensity) { S.intensity = intensity || S.intensity; MiniChat.send(text); },
            onStop: function () { MiniChat.stop(); }
        });

        S.human = new CN.HumanStore({
            designIntensity: S.intensity,
            timeoutMs: 1800000,   // ★ 2026-09-23：人工门默认超时 30 分钟（原 120s）
            submitter: function (node, action, payload) { return submitConfirm(node, action, payload); }
        });
        S.confirmBar = new CN.ConfirmBar(S.el.confirmBar, S.human, {
            uploadUrl: profile.uploadUrl || '',
            currentConvoId: function () { return S ? S.conversationId : ''; },
            // ★ T10-6 B7a(2026-09-16)（内核污染 R12）：上传附加参数由 **profile 自述**
            //   （`profile.accountName`，缺省空串 → 不上传该键）。原实现把"本页无公司主体"
            //   这类业务断言写进内核，现内核不认识该键的业务含义（仅透传）。
            formParams: function () {
                var v = (S && S.profile && S.profile.accountName) || '';
                return v ? { accountName: String(v) } : {};
            },
            // 服务端操作栏 → 统一操作提交（对齐 App.submitOperation 的端点分流）
            onOperation: function (node, opCode, payload) {
                return submitOperation({ node: node, processInstId: node.processInstId, activityId: node.activityId }, opCode, payload);
            }
        });

        // --- 事件内核 ---
        S.store = new CN.EventStore();
        S.resolver = new CN.EventTreeResolver();
        S.channels = new CN.StreamChannel({ maxChars: 32 * 1024, sink: sinkStream });
        S.transport = new CN.Transport({ silent: false });
        S.bus = new CN.Bus();
        S.ctx = {
            state: { stats: {}, stream: { count: {}, chars: 0, phase: '' }, tool: { count: {} }, conn: { completed: false, errors: [] } },
            store: S.store,
            resolver: S.resolver,
            channels: S.channels,
            human: S.human,
            ui: {},                                   // 无任务面板/工具卡：仅域插件兜底（human 域不读 ui）
            log: {
                info: function (m) { log('log', m); },
                warn: function (m) { log('warn', m); },
                error: function (m) { log('error', m); }
            },
            meta: { isForeground: function () { return true; } }
        };
        S.ctx.isForeground = S.ctx.meta.isForeground;
        S.bus.setContext(S.ctx);
        // 确认入口归一：human_confirm / guard_escalation 直接复用既有 HumanDomain（不复制其归一逻辑）
        if (CN.domains && CN.domains.human) S.bus.useDomain(CN.domains.human);
        else log('warn', 'HumanDomain 未加载：human_confirm 将由 MiniChat 兜底接收');

        // 订阅：按事件类型注册表全量订阅（唯一来源，不臆造事件名；避免 Bus 报 no consumer）
        var types = (CN.EventTypes && CN.EventTypes.TYPES) || [];
        types.forEach(function (t) { S.bus.subscribe(t, 'minichat', onEvent); });
        ((CN.EventTypes && CN.EventTypes.LOCAL_EVENTS) || []).forEach(function (t) { S.bus.subscribe(t, 'minichat', onEvent); });

        S.ready = true;
        log('log', '已就绪：mount=#' + (mount.id || '(inline)') + ', profile=' + (profile.id || '-') +
            ', workMode=' + workMode() + ', conversationId=' + conversationId);
        MiniChat.appendNotice(profile.welcomeTitle || '流程对话已就绪：描述你要对当前流程做的改动即可。');
        return MiniChat;
    };

    /** 当前工作模式（options.profile.workMode 优先，缺省 architect）
     *  ★ T16(2026-09-16)：已降级为派生兼容值 —— 后端以 entryProfile 为权威并反推回填本值。 */
    function workMode() {
        var w = S && S.profile && S.profile.workMode;
        return w || DEFAULT_WORK_MODE;
    }

    /** ★ T16(2026-09-16) 当前入口 profile（会话权威粘性键）= profile.id；
     *  缺省空串 → 后端回退"由 workMode 推导"。与 `workMode()` 并存下发直到后端读取点迁移完成。 */
    function entryProfile() {
        return (S && S.profile && S.profile.id) || '';
    }

    /** 流式通道 → 视图（token 正文 / thinking 折叠块 / tool_output 忽略（抽屉无工具卡）） */
    function sinkStream(channelId, text, meta) {
        if (!S || !S.messages) return;
        var kind = (meta && meta.kind) || '';
        if (kind === 'thinking') { S.messages.streamThinking(text); return; }
        if (kind === 'tool_output') { log('log', '工具输出(' + channelId + ')：' + text.slice(0, 80)); return; }
        S.messages.streamAssistant(text);
    }

    MiniChat.destroy = function () {
        if (!S) return MiniChat;
        try { if (S.transport) S.transport.closeAll('destroy'); } catch (e) { log('error', 'closeAll 失败: ' + e.message); }
        try { if (S.wrap && S.wrap.parentNode) S.wrap.parentNode.removeChild(S.wrap); }
        catch (e) { log('error', 'DOM 卸载失败: ' + e.message); }
        S = null;
        log('log', '已销毁');
        return MiniChat;
    };

    MiniChat.isReady = function () { return !!(S && S.ready); };

    MiniChat.appendNotice = function (text) {
        if (!S || !S.messages || text == null || String(text).trim() === '') return MiniChat;
        S.messages.append('info', text);
        return MiniChat;
    };

    /** 停止当前流（不销毁对话） */
    MiniChat.stop = function () {
        if (!S) return MiniChat;
        try { S.transport.close(S.conversationId, 'user-stop'); } catch (e) { log('error', '停止失败: ' + e.message); }
        S.busy = false;
        S.composer.busy(false);
        S.messages.finishAssistant();
        S.messages.append('info', '已停止生成');
        return MiniChat;
    };

    // ==================== ★ T7-4(2026-09-15) 发送前知识检索（kbAutoSearch） ====================

    /**
     * kbAutoSearch 配置（profile 驱动，默认关闭）：
     *   profile.kbAutoSearch = true                                  → 开启，topK=5 / threshold=0.0
     *   profile.kbAutoSearch = {enabled, topK, threshold, endpoint}   → 细粒度
     * 说明：threshold 默认 0.0（不过滤、按相似度排序返回 topK），因本地嵌入为测试替身、
     * 分数绝对值偏低；生产接入真实 embedding 后应上调（如 0.3~0.7）。
     */
    function kbAutoSearchConfig() {
        var p = (S && S.profile) || {};
        var c = p.kbAutoSearch;
        if (c === true) return { enabled: true, topK: 5, threshold: 0.0, endpoint: '/api/v1/knowledge/search', timeoutMs: 12000 };
        if (c && typeof c === 'object') {
            return {
                enabled: c.enabled !== false,
                topK: c.topK || 5,
                threshold: (typeof c.threshold === 'number') ? c.threshold : 0.0,
                endpoint: c.endpoint || '/api/v1/knowledge/search',
                // ★ A5/S6(2026-11-16)：检索超时可配（服务端实测 7.6–30.8s，8s 固定值必然失败）
                timeoutMs: c.timeoutMs || 12000,
                probeEndpoint: c.probeEndpoint || '/api/v1/knowledge/index/health'
            };
        }
        return { enabled: false };
    }

    /**
     * ★ A5/S6(2026-11-16)：知识服务连通性探针（3s，up 复用 60s / down 冷却 60s 后自动重探）。
     * 与 `shared/chatnext-base/App.js` 的 `_kbProbe` 同口径：只探"在不在"，不探"快不快"。
     */
    var KB_PROBE_TTL = 60000;
    var kbProbeState = { state: 'unknown', at: 0, note: '', retryAt: 0 };
    function probeKnowledge(cfg, cb) {
        var now = Date.now();
        if (kbProbeState.state === 'down' && now < kbProbeState.retryAt) { cb(false, kbProbeState.note || '知识服务不可用'); return; }
        if (kbProbeState.state === 'up' && (now - kbProbeState.at) < KB_PROBE_TTL) { cb(true, ''); return; }
        var done = false;
        function fin(ok, note) {
            if (done) return;
            done = true;
            kbProbeState.state = ok ? 'up' : 'down';
            kbProbeState.at = Date.now();
            kbProbeState.note = note || '';
            if (!ok) kbProbeState.retryAt = Date.now() + KB_PROBE_TTL;
            cb(ok, note || '');
        }
        try {
            var xhr = new XMLHttpRequest();
            xhr.open('GET', cfg.probeEndpoint || '/api/v1/knowledge/index/health', true);
            xhr.timeout = 3000;
            xhr.onreadystatechange = function () {
                if (xhr.readyState !== 4) return;
                if (xhr.status === 0) { fin(false, '探针超时/网络不可达'); return; }
                if (xhr.status < 200 || xhr.status >= 300) { fin(false, '探针 HTTP ' + xhr.status); return; }
                var j = null;
                try { j = JSON.parse(xhr.responseText); } catch (e) { fin(false, '探针响应不可解析'); return; }
                var idx = (j && j.index) || {};
                if (j && j.success === false) { fin(false, '探针返回失败'); return; }
                if (idx.available === false) { fin(false, '索引不可用'); return; }
                fin(true, '');
            };
            xhr.ontimeout = function () { fin(false, '探针超时(3s)'); };
            xhr.onerror = function () { fin(false, '探针网络错误'); };
            xhr.send();
        } catch (e) {
            fin(false, (e && e.message) || String(e));
        }
    }

    /**
     * 发送前检索知识库（POST /api/v1/knowledge/search）。
     * 失败/为空都**不阻断发送**，但必须显式反馈（不静默）。
     */
    function searchKnowledge(query, cfg, cb) {
        var payload = {
            query: query,
            topK: cfg.topK,
            threshold: cfg.threshold,
            conversationId: S ? S.conversationId : '',
            sceneId: SCENE_ID
        };
        var done = false;
        function finish(err, outcome) { if (done) return; done = true; cb(err, outcome); }
        var timeoutMs = cfg.timeoutMs || 12000;
        var timedOut = false;
        var startedAt = Date.now();
        try {
            var xhr = new XMLHttpRequest();
            xhr.open('POST', cfg.endpoint, true);
            xhr.setRequestHeader('Content-Type', 'application/json');
            xhr.timeout = timeoutMs;
            xhr.onreadystatechange = function () {
                if (xhr.readyState !== 4) return;
                // ★ A5/S6(2026-11-16)：status=0 = 超时/中止/不可达，不是 HTTP 状态码
                //   浏览器先派发 readyState=4/status=0 再派发 ontimeout，故用"已耗时"兜底判定
                if (xhr.status === 0) {
                    var isTimeout = timedOut || (Date.now() - startedAt) >= (timeoutMs - 200);
                    finish(isTimeout ? ('检索超时(' + Math.round(timeoutMs / 1000) + 's)') : '网络中断/请求被中止', null);
                    return;
                }
                if (xhr.status !== 200) {
                    finish('HTTP ' + xhr.status, null);
                    return;
                }
                var data;
                try { data = JSON.parse(xhr.responseText || '{}'); }
                catch (e) { finish('响应解析失败: ' + e.message, null); return; }
                var items = data.items || [];
                var refs = items.map(function (r) {
                    return {
                        docId: r.docId || '', kbId: r.kbId || '', title: r.title || '',
                        chunkId: r.chunkId || '', score: (r.score == null ? null : Number(r.score)),
                        snippet: (r.content ? String(r.content).slice(0, 200) : '')
                    };
                });
                finish(null, { refs: refs, hitLogId: data.hitLogId || '', note: data.note || '',
                           available: data.knowledgeServiceAvailable !== false });
            };
            xhr.ontimeout = function () { timedOut = true; finish('检索超时(' + Math.round(timeoutMs / 1000) + 's)', null); };
            xhr.onerror = function () { finish('网络错误（知识服务不可达）', null); };
            xhr.send(JSON.stringify(payload));
        } catch (e) {
            finish(e.message || String(e), null);
        }
    }

    /** 引用块渲染（一条 info 气泡；标题 + 相似度，便于人工判断相关度） */
    function appendKbReferences(refs, hitLogId) {
        var lines = refs.map(function (r, i) {
            var score = (r.score == null || isNaN(r.score)) ? '-' : r.score.toFixed(4);
            return (i + 1) + '. ' + (r.title || r.docId || '(无标题)') + '（score ' + score + '）';
        });
        S.messages.append('info', '知识引用 ' + refs.length + ' 条' + (hitLogId ? '（hitLog ' + hitLogId.slice(0, 8) + '）' : '') + '：\n' + lines.join('\n'));
    }

    /**
     * 发送一条消息。
     * ★ 每次都重新调用 options.context()，把结果放进 ChatRequest 的 `context` 字段
     *   （后端 StudioChatSseController 解析 context → ChatRequest.context → 路由层注入 sceneContext）。
     * ★ T7-4：开启 kbAutoSearch 时，发送前先检索知识库，命中则以 `context.kbReferences`
     *   随请求下发（供流程/LLM 侧使用）并在对话内展示引用；检索失败不影响发送。
     */
    MiniChat.send = function (text) {
        if (!S || !S.ready) { log('error', 'send 失败：未初始化'); return MiniChat; }
        var content = (text == null ? '' : String(text)).trim();
        if (!content) return MiniChat;
        if (S.busy) { log('warn', '上一轮未结束，忽略本次发送'); return MiniChat; }

        // --- 上下文（每次发送重新取，跟随宿主上报的当前流程） ---
        var ctxObj = {};
        try {
            if (typeof S.options.context === 'function') ctxObj = S.options.context() || {};
        } catch (e) {
            log('error', 'context() 调用失败，按空上下文发送: ' + e.message);
            ctxObj = {};
        }

        S.messages.append('user', content);
        S.messages.startAssistant();
        S.busy = true;
        S.composer.busy(true);

        var kbCfg = kbAutoSearchConfig();
        if (!kbCfg.enabled) {
            startStream(content, ctxObj);
            return MiniChat;
        }
        S.messages.append('info', '正在检索知识库…');
        // ★ A5/S6(2026-11-16)：先探连通性 —— 不可用时立即按"无知识模式"继续（不白等超时）
        probeKnowledge(kbCfg, function (kbOk, kbNote) {
            if (!S) return;
            if (!kbOk) {
                S.messages.append('info', '知识检索不可用（' + kbNote + '）：本轮按无知识模式继续，'
                    + '流程与快捷卡操作不受影响；60 秒后自动重试连接。');
                startStream(content, ctxObj);
                return;
            }
            searchKnowledge(content, kbCfg, function (err, outcome) {
                if (!S) return;
                if (err) {
                    log('error', '知识检索失败（已跳过，不影响本次对话）: ' + err);
                    S.messages.append('info', '知识检索失败：' + err + '（已跳过，不影响本次对话）');
                    startStream(content, ctxObj);
                    return;
                }
                if (outcome.available === false) {
                    log('warn', '知识检索服务不可用: ' + (outcome.note || ''));
                    S.messages.append('info', '知识检索服务不可用' + (outcome.note ? '：' + outcome.note : ''));
                }
                if (outcome.refs && outcome.refs.length) {
                    ctxObj.kbReferences = outcome.refs;
                    if (outcome.hitLogId) ctxObj.kbHitLogId = outcome.hitLogId;
                    appendKbReferences(outcome.refs, outcome.hitLogId);
                    log('log', '知识检索命中 ' + outcome.refs.length + ' 条，已注入 context.kbReferences');
                } else {
                    S.messages.append('info', '未检索到相关知识（query: ' + content.slice(0, 60) + '）');
                }
                startStream(content, ctxObj);
            });
        });
        return MiniChat;
    };

    /** 打开 SSE 流并把上下文随请求下发（★ T7-4 由 send 的检索分支回调调用） */
    function startStream(content, ctxObj) {
        if (!S) return;
        S.ctx.state.conn.completed = false;      // 每轮复位（对齐 App.send）
        S.ctx.state.conn.errors = [];
        try { S.channels.prune(); } catch (e) { log('warn', 'channels.prune 失败: ' + e.message); }

        var params = 'content=' + encodeURIComponent(content) +
            '&sceneId=' + encodeURIComponent(SCENE_ID) +
            '&sessionId=' + encodeURIComponent(S.sessionId || '') +
            '&conversationId=' + encodeURIComponent(S.conversationId || '') +
            '&workMode=' + encodeURIComponent(workMode()) +
            // ★ T16(2026-09-16)：入口 profile（权威粘性键）与 workMode 同点下发
            '&entryProfile=' + encodeURIComponent(entryProfile()) +
            '&designIntensity=' + encodeURIComponent(S.intensity);
        // ★ 上下文随请求下发（空对象则不带该参数，保持其它页面口径不变）
        var keys = Object.keys(ctxObj);
        if (keys.length) params += '&context=' + encodeURIComponent(JSON.stringify(ctxObj));
        log('log', '发送：len=' + content.length + ', context=' + JSON.stringify(ctxObj));

        var emitter = S.transport.open(params, {
            onOpen: function () { log('log', '流已建立'); },
            onError: function (msg) {
                if (!S || !S.busy) return;      // 人工关卡流结束也走 error：与 App 同口径忽略
                S.busy = false;
                S.composer.busy(false);
                var pending = S.human.pending().length > 0;
                if (pending) {
                    log('log', '流结束（等待人工处理），不视为错误');
                    S.messages.finishAssistant();
                    return;
                }
                log('warn', '流错误: ' + msg);
                S.messages.finishAssistant();
                S.messages.append('error', '流连接中断：' + msg);
            },
            onClose: function () { log('log', '流已关闭'); }
        }, S.conversationId);
        S.bus.bind(emitter, { conversationId: S.conversationId, sessionId: S.sessionId });
    }

    /* ================= 事件消费 ================= */

    /** 已消费事件（Bus 订阅回调）：ctx, data, type */
    function onEvent(ctx, data, type) {
        if (!S) return;
        data = data || {};
        // 1) 事件账本（与 App 同一条链；失败不阻断对话）
        try { S.resolver.apply(S.store, type, data); }
        catch (e) { log('error', '事件入树失败 type=' + type + ': ' + e.message); }
        // 2) 事件 → 视图/状态
        switch (type) {
            case 'token':
                S.channels.push('token', data.text || '', 'token');
                break;
            case 'thinking':
            case 'flow_thinking':
                S.channels.push('thinking', data.detail || data.text || data.mdContent || '', 'thinking');
                break;
            case 'tool_call': {
                var name = data.toolName || data.name || '';
                S.toolCount[name] = (S.toolCount[name] || 0) + 1;
                // ★ 人工关卡：tool_call(human_confirm) 是确认的第二入口（口径对齐 ToolDomain L18-24）
                if (name === 'human_confirm' || name === 'build_user_confirm') {
                    var payload = data.arguments;
                    if (typeof payload === 'string') { try { payload = JSON.parse(payload); } catch (e) { payload = {}; } }
                    payload = payload || {};
                    if (!payload.confirmId && data.confirmId) payload.confirmId = data.confirmId;
                    if (S.human) S.human.receive(payload);
                }
                break;
            }
            case 'guard_escalation':
            case 'human_confirm':
                // 正常由 HumanDomain 归一接收；HumanDomain 未加载时兜底（确认不丢）
                if (!(CN.domains && CN.domains.human) && S.human) S.human.receive(data);
                break;
            case 'human_auto_passed':
                if (!(CN.domains && CN.domains.human) && S.human) S.human.onAutoPassed(data);
                break;
            case '_confirm_response':
                if (S.human) S.human.onResponse(data);
                break;
            case 'complete':
                // 仅 complete 为**会话终态**（对齐 App/ConnDomain：flow_completed 属流程域事件，
                // 可能出现在同一轮对话中间，不作为终态处理，避免过早收口）
                S.ctx.state.conn.completed = true;
                S.messages.finishAssistant(data.content || data.summary || '');
                S.busy = false;
                S.composer.busy(false);
                // 一次性流：complete 后关闭（禁止自动重连，避免重复执行）
                setTimeout(function () { if (S) S.transport.close(S.conversationId, 'terminal:' + type); }, 30);
                break;
            case 'error':
                // 流完成守卫：complete 之后的 error 多为流结束信号（与 App/ConnDomain 同口径）
                if (S.ctx.state.conn.completed) break;
                if (!data.message && !data.reason) break;
                S.messages.showError(data.message || data.reason);
                S.busy = false;
                S.composer.busy(false);
                break;
            default:
                break;
        }
        // 3) 回抛宿主（画布刷新等宿主级动作由宿主判定，MiniChat 不臆造事件名）
        if (typeof S.options.onEvent === 'function') {
            try { S.options.onEvent(type, data); }
            catch (e) { log('error', 'onEvent 回调异常 type=' + type + ': ' + e.message); }
        }
    }

    /* ================= 人工确认提交 ================= */

    /**
     * 确认提交（HumanStore.submitter）。
     * 端点分流与载荷口径对齐 App._submitConfirm（含 `cfm_`/`wf_` 前缀启发式与 processInstId 续跑路由）。
     */
    function submitConfirm(node, action, payload) {
        return new Promise(function (resolve, reject) {
            var confirmId = node.confirmId || '';
            var pid = node.processInstId || currentPid();
            // FILE_UPLOAD/INPUT/APPROVAL 等带真实 processInstId 的确认必须走 /confirm（才会 resumeActivity）
            var resumeByPid = !!pid && node.type !== 'CONFIRM' && node.type !== 'CHOICE';
            var isHumanAgent = resumeByPid ||
                (confirmId && confirmId.indexOf('wf_') !== 0 && confirmId.indexOf('cfm_') !== 0 && confirmId.length > 10);
            var url = chatBase() + (isHumanAgent ? '/confirm' : '/build-confirm');
            var body = { sessionId: S.sessionId, action: action, conversationId: S.conversationId };
            if (isHumanAgent && resumeByPid) body.confirmId = pid;
            else if (confirmId) body.confirmId = confirmId;
            if (payload && Object.keys(payload).length) {
                if (isHumanAgent) {
                    var d = { operation: action === 'REJECT' ? 'REJECT' : 'RESUME', activityId: node.activityId || '' };
                    for (var k in payload) if (Object.prototype.hasOwnProperty.call(payload, k)) d[k] = payload[k];
                    body.data = d;
                } else {
                    body.modifications = payload;
                }
            }
            log('log', '确认提交：url=' + url + ', resumeByPid=' + resumeByPid + ', confirmId=' + (body.confirmId || '(none)'));
            var xhr = new XMLHttpRequest();
            xhr.open('POST', url, true);
            xhr.setRequestHeader('Content-Type', 'application/json');
            xhr.onreadystatechange = function () {
                if (xhr.readyState !== 4) return;
                if (xhr.status !== 200) { reject(new Error('HTTP ' + xhr.status)); return; }
                var resp = null;
                try { resp = JSON.parse(xhr.responseText); } catch (e) { /* 非 JSON 响应 */ }
                if (resp && resp.success === false) {
                    var msg = resp.message || resp.error || '确认提交失败';
                    if (String(msg).indexOf('无等待') >= 0 || String(msg).indexOf('已自动') >= 0) {
                        log('log', '确认已自动完成，流程继续');
                        resolve({ auto: true });
                        return;
                    }
                    reject(new Error(msg));
                    return;
                }
                // 本地回执 → HumanStore 收敛（经总线，与旧协议同形）
                try {
                    S.bus.emitLocal('_confirm_response', {
                        confirmId: confirmId, action: action, confirmType: node.type,
                        http: 200, response: xhr.responseText, auto: false
                    });
                } catch (e) { log('warn', 'emitLocal(_confirm_response) 失败: ' + e.message); }
                resolve(resp);
            };
            xhr.onerror = function () { reject(new Error('网络错误')); };
            xhr.send(JSON.stringify(body));
        });
    }

    /**
     * 统一操作提交（ConfirmBar.options.onOperation）。
     * 特殊操作（SPECIAL_SEND / WITHDRAW / RETURN / APPROVE / DELEGATE_H2A|H2H|H2T /
     * INTERVENE_EXCEPTION / ROUTE_TO）→ /human-op；
     * 其余（SEND/RESUME/PAUSE/TERMINATE）→ 确认续跑链（有节点走 HumanStore 状态机，无节点直接提交）。
     */
    function submitOperation(opts, opCode, payload) {
        opts = opts || {}; payload = payload || {};
        var pid = opts.processInstId || currentPid();
        if (!pid) return Promise.reject(new Error('缺少 processInstId，无法执行操作'));
        if (SPECIAL_OPS.indexOf(opCode) >= 0) {
            var body = { processInstId: pid, activityId: opts.activityId || '', operation: opCode, conversationId: S.conversationId };
            if (payload.reason) body.reason = payload.reason;
            if (payload.targetActivityId) body.targetActivityId = payload.targetActivityId;
            if (payload.delegateContext) body.delegateContext = payload.delegateContext;
            return postHumanOp(body, opCode);
        }
        if (opts.node) {
            var action = (opCode === 'TERMINATE') ? 'REJECT' : 'CONFIRM';
            return S.human.submit(opts.node, action, { operation: opCode, activityId: opts.activityId || '' });
        }
        return postHumanOp({ processInstId: pid, activityId: opts.activityId || '', operation: opCode, conversationId: S.conversationId }, opCode);
    }

    /** POST /api/studio/chat/human-op（body 契约见 App.sendHumanOp） */
    function postHumanOp(body, label) {
        return new Promise(function (resolve, reject) {
            var xhr = new XMLHttpRequest();
            xhr.open('POST', chatBase() + '/human-op', true);
            xhr.setRequestHeader('Content-Type', 'application/json');
            xhr.onreadystatechange = function () {
                if (xhr.readyState !== 4) return;
                var resp = null;
                try { resp = JSON.parse(xhr.responseText); } catch (e) { /* 非 JSON */ }
                var ok = xhr.status === 200 && resp && resp.success !== false;
                log('log', 'human-op ' + label + '：http=' + xhr.status + ', success=' + ok);
                if (ok) { resolve(resp); return; }
                reject(new Error((resp && (resp.error || resp.message)) || ('操作 ' + label + ' 被拒绝')));
            };
            xhr.onerror = function () { reject(new Error('网络错误')); };
            xhr.send(JSON.stringify(body));
        });
    }

    CN.MiniChat = MiniChat;
    log('log', 'MiniChat 已加载');
})(window);
