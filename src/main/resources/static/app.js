(function () {
    'use strict';

    var state = {
        token: '',
        conversations: [],
        agents: [],
        tools: [],
        settings: null,
        models: [],
        currentModelId: '',
        showTrash: false,
        searchQuery: '',
        activeConversationId: '',
        eventSource: null,
        abortController: null,
        currentAi: null,
        streaming: false,
        tasks: new Map()
    };

    function $(id) { return document.getElementById(id); }

    function token() { return localStorage.getItem('chatnext.token') || ''; }

    function setToken(value) {
        state.token = value || '';
        if (state.token) {
            localStorage.setItem('chatnext.token', state.token);
        } else {
            localStorage.removeItem('chatnext.token');
        }
    }

    async function api(path, options) {
        var opts = options || {};
        var headers = Object.assign({}, opts.headers || {});
        headers['X-ChatNext-Token'] = state.token || token();
        if (opts.body && !headers['Content-Type']) {
            headers['Content-Type'] = 'application/json';
        }
        var response = await fetch(path, Object.assign({}, opts, { headers: headers }));
        if (response.status === 401) {
            showTokenModal();
            throw new Error('unauthorized');
        }
        if (!response.ok) {
            var text = await response.text();
            throw new Error(text || ('HTTP ' + response.status));
        }
        if (response.status === 204) {
            return null;
        }
        return response.json();
    }

    function escapeHtml(value) {
        return String(value == null ? '' : value)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    function inlineMarkdown(value) {
        var html = escapeHtml(value);
        html = html.replace(/`([^`]+)`/g, '<code>$1</code>');
        html = html.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
        html = html.replace(/\n/g, '<br>');
        return html;
    }

    function renderMarkdown(value) {
        var text = String(value == null ? '' : value);
        var parts = text.split('```');
        var html = '';
        for (var i = 0; i < parts.length; i++) {
            if (i % 2 === 0) {
                html += inlineMarkdown(parts[i]);
            } else {
                var code = parts[i];
                var firstNewline = code.indexOf('\n');
                if (firstNewline >= 0 && /^[a-zA-Z0-9_+-]*$/.test(code.substring(0, firstNewline).trim())) {
                    code = code.substring(firstNewline + 1);
                }
                html += '<pre><code>' + escapeHtml(code) + '</code></pre>';
            }
        }
        return html;
    }

    function scrollToBottom() {
        var messages = $('messages');
        messages.scrollTop = messages.scrollHeight;
    }

    function setStatus(text, kind) {
        var el = $('streamStatus');
        el.textContent = text;
        el.className = 'status ' + (kind || 'idle');
    }

    function clearMessages() {
        $('messages').innerHTML = '';
    }

    function appendMessage(role, text) {
        var container = $('messages');
        var wrapper = document.createElement('div');
        wrapper.className = 'msg ' + role;

        var avatar = document.createElement('div');
        avatar.className = 'avatar';
        avatar.textContent = role === 'user' ? 'U' : 'AI';

        var bubble = document.createElement('div');
        bubble.className = 'bubble';

        var label = document.createElement('div');
        label.className = 'role-label';
        label.textContent = role === 'user' ? '你' : 'chatnext';

        var thinking = document.createElement('div');
        thinking.className = 'thinking';
        thinking.style.display = 'none';

        var content = document.createElement('div');
        content.className = 'content';
        content.innerHTML = renderMarkdown(text || '');

        bubble.appendChild(label);
        bubble.appendChild(thinking);
        bubble.appendChild(content);
        wrapper.appendChild(avatar);
        wrapper.appendChild(bubble);
        container.appendChild(wrapper);
        scrollToBottom();

        return { wrapper: wrapper, content: content, thinking: thinking, raw: text || '', thinkingRaw: '' };
    }

    function renderConversations() {
        var list = $('conversationList');
        list.innerHTML = '';
        if (!state.conversations.length) {
            var empty = document.createElement('div');
            empty.className = 'empty';
            empty.textContent = state.showTrash ? '回收站为空' : (state.searchQuery ? '没有匹配的会话' : '还没有会话');
            list.appendChild(empty);
            return;
        }
        state.conversations.forEach(function (conversation) {
            var item = document.createElement('div');
            item.className = 'conversation-item' + (conversation.id === state.activeConversationId ? ' active' : '');
            item.title = conversation.title || '';

            var title = document.createElement('span');
            title.className = 'title';
            title.textContent = conversation.title || '未命名会话';
            item.appendChild(title);

            var actions = document.createElement('span');
            actions.className = 'actions';
            if (state.showTrash) {
                actions.appendChild(actionButton('↩', '恢复', function () { restoreConversation(conversation); }));
                actions.appendChild(actionButton('✕', '彻底删除', function () { purgeConversation(conversation); }));
            } else {
                actions.appendChild(actionButton('✎', '重命名', function () { renameConversation(conversation); }));
                actions.appendChild(actionButton('⤓', '导出 Markdown', function () { exportConversation(conversation); }));
                actions.appendChild(actionButton('🗑', '删除', function () { deleteConversation(conversation); }));
            }
            item.appendChild(actions);

            if (!state.showTrash) {
                item.addEventListener('click', function () { selectConversation(conversation.id); });
            }
            list.appendChild(item);
        });
    }

    function actionButton(label, title, handler) {
        var button = document.createElement('button');
        button.type = 'button';
        button.textContent = label;
        button.title = title;
        button.addEventListener('click', function (event) {
            event.stopPropagation();
            handler();
        });
        return button;
    }

    async function renameConversation(conversation) {
        var title = window.prompt('重命名会话', conversation.title || '');
        if (title === null) { return; }
        await api('/api/chat/conversations/' + encodeURIComponent(conversation.id) + '/title', {
            method: 'PUT',
            body: JSON.stringify({ title: title })
        });
        await loadConversations();
    }

    async function deleteConversation(conversation) {
        if (!window.confirm('删除会话「' + (conversation.title || '') + '」？可在回收站恢复。')) { return; }
        await api('/api/chat/conversations/' + encodeURIComponent(conversation.id), { method: 'DELETE' });
        if (state.activeConversationId === conversation.id) {
            state.activeConversationId = '';
        }
        await loadConversations();
    }

    async function restoreConversation(conversation) {
        await api('/api/chat/conversations/' + encodeURIComponent(conversation.id) + '/restore', { method: 'POST' });
        await loadConversations();
    }

    async function purgeConversation(conversation) {
        if (!window.confirm('彻底删除会话「' + (conversation.title || '') + '」？该操作不可恢复。')) { return; }
        await api('/api/chat/conversations/' + encodeURIComponent(conversation.id) + '/purge', { method: 'DELETE' });
        await loadConversations();
    }

    function exportConversation(conversation) {
        window.open('/api/chat/conversations/' + encodeURIComponent(conversation.id)
            + '/export?token=' + encodeURIComponent(token()), '_blank');
    }

    async function loadConversations() {
        var url = '/api/chat/conversations';
        if (state.showTrash) {
            url = '/api/chat/conversations/trash';
        } else if (state.searchQuery) {
            url = '/api/chat/conversations/search?q=' + encodeURIComponent(state.searchQuery);
        }
        state.conversations = await api(url);
        renderConversations();
    }

    async function selectConversation(id) {
        if (state.streaming) {
            return;
        }
        state.activeConversationId = id;
        renderConversations();
        clearMessages();
        var results = await Promise.all([
            api('/api/chat/conversations/' + encodeURIComponent(id) + '/messages'),
            api('/api/chat/conversations/' + encodeURIComponent(id) + '/events')
        ]);
        var messages = results[0];
        var events = results[1];
        if (!messages.length) {
            appendMessage('assistant', '这是一个新会话。输入消息开始。');
        } else {
            messages.forEach(function (message) {
                appendMessage(message.role === 'user' ? 'user' : 'assistant', message.content);
            });
        }
        renderStoredEvents(events);
        loadConversationModel();
        setStatus('空闲', 'idle');
    }

    async function newConversation() {
        if (state.streaming) {
            return;
        }
        state.showTrash = false;
        state.searchQuery = '';
        var trashBtn = $('trashBtn');
        if (trashBtn) { trashBtn.textContent = '回收站'; }
        var search = $('conversationSearch');
        if (search) { search.value = ''; }
        var conversation = await api('/api/chat/conversations', {
            method: 'POST',
            body: JSON.stringify({ title: 'New conversation' })
        });
        state.activeConversationId = conversation.id;
        await loadConversations();
        clearMessages();
        resetTasks();
        appendMessage('assistant', '新会话已创建。输入消息开始，或从右侧查看工具。');
        setStatus('空闲', 'idle');
    }

    function resetTasks() {
        state.tasks.clear();
        $('taskList').innerHTML = '<div class="empty">本轮还没有任务事件</div>';
    }

    function upsertTask(id, title, status, meta) {
        var key = String(id);
        var el = state.tasks.get(key);
        if (!el) {
            var empty = $('taskList').querySelector('.empty');
            if (empty) {
                empty.remove();
            }
            el = document.createElement('div');
            el.className = 'task-item';
            var titleRow = document.createElement('div');
            titleRow.className = 'task-title';
            var dot = document.createElement('span');
            dot.className = 'dot';
            var text = document.createElement('span');
            text.className = 'task-text';
            titleRow.appendChild(dot);
            titleRow.appendChild(text);
            var metaEl = document.createElement('div');
            metaEl.className = 'task-meta';
            el.appendChild(titleRow);
            el.appendChild(metaEl);
            $('taskList').appendChild(el);
            state.tasks.set(key, el);
            el._text = text;
            el._meta = metaEl;
        }
        el._text.textContent = title;
        el.className = 'task-item ' + (status || 'running');
        if (meta !== undefined && meta !== null) {
            el._meta.textContent = String(meta);
        }
    }

    function applyToolTask(data) {
        var meta = '';
        if (data.arguments) {
            meta += '参数: ' + data.arguments + '\n';
        }
        if (data.result) {
            meta += '结果: ' + data.result;
        }
        var status = data.status === 'error' ? 'error' : (data.status === 'running' ? 'running' : 'done');
        upsertTask('tool-' + (data.id || data.name), '工具 ' + (data.name || ''), status, meta);
    }

    function renderStoredEvents(events) {
        resetTasks();
        (events || []).forEach(function (event) {
            if (event.type === 'tool_call' && event.data) {
                applyToolTask(event.data);
            }
        });
    }

    function renderTools() {
        var list = $('toolList');
        list.innerHTML = '';
        state.tools.forEach(function (tool) {
            var chip = document.createElement('div');
            chip.className = 'tool-chip';
            var name = document.createElement('span');
            name.textContent = tool.name;
            var desc = document.createElement('span');
            desc.textContent = tool.description;
            desc.title = tool.description;
            chip.appendChild(name);
            chip.appendChild(desc);
            list.appendChild(chip);
        });
    }

    function renderAgents() {
        var select = $('agentSelect');
        select.innerHTML = '';
        state.agents.forEach(function (agent) {
            var option = document.createElement('option');
            option.value = agent.id;
            option.textContent = agent.name + ' · ' + agent.description;
            select.appendChild(option);
        });
    }

    function updateModelBadge() {
        var select = $('modelSelect');
        if (!select) { return; }
        if (state.currentModelId) {
            select.value = state.currentModelId;
        }
        var current = state.models.filter(function (m) { return m.id === state.currentModelId; })[0];
        select.title = current ? ((current.displayName || current.name) + ' · 当前会话')
            : '跟随默认模型';
    }

    async function loadModels() {
        try {
            var result = await api('/api/chat/llm/models');
            state.models = (result.models || []).filter(function (m) { return m.enabled !== false; });
            renderModelSelect();
        } catch (error) {
            // 模型列表失败不阻断对话
        }
    }

    function renderModelSelect() {
        var select = $('modelSelect');
        if (!select) { return; }
        select.innerHTML = '';
        state.models.forEach(function (m) {
            var option = document.createElement('option');
            option.value = m.id;
            option.textContent = m.displayName || m.name;
            select.appendChild(option);
        });
        updateModelBadge();
    }

    async function loadConversationModel() {
        if (!state.activeConversationId) {
            state.currentModelId = '';
            updateModelBadge();
            return;
        }
        try {
            var result = await api('/api/chat/conversations/'
                + encodeURIComponent(state.activeConversationId) + '/model');
            state.currentModelId = result.modelId || '';
            updateModelBadge();
        } catch (error) {
            state.currentModelId = '';
        }
    }

    async function switchModel(modelId) {
        if (!state.activeConversationId || !modelId) { return; }
        await api('/api/chat/conversations/' + encodeURIComponent(state.activeConversationId) + '/model', {
            method: 'PUT',
            body: JSON.stringify({ modelId: modelId })
        });
        state.currentModelId = modelId;
        updateModelBadge();
        setStatus('已切换模型', 'idle');
    }

    function finishStream(ai, statusText, statusKind) {
        if (ai) {
            ai.wrapper.classList.remove('typing');
        }
        state.streaming = false;
        state.eventSource = null;
        state.abortController = null;
        state.currentAi = null;
        $('sendBtn').textContent = '发送';
        setStatus(statusText, statusKind);
        loadConversations().catch(function () {});
    }

    function resolveAgentFromText(text) {
        for (var i = 0; i < state.agents.length; i++) {
            var agent = state.agents[i];
            if (text.indexOf('@' + agent.name) >= 0 || text.indexOf('@' + agent.id) >= 0) {
                $('agentSelect').value = agent.id;
                return;
            }
        }
    }

    function sendMessage() {
        var input = $('input');
        var text = input.value.trim();
        if (!text || state.streaming) {
            return;
        }
        resolveAgentFromText(text);
        hideMentionMenu();
        input.value = '';
        input.style.height = 'auto';
        var welcome = $('welcome');
        if (welcome) {
            welcome.remove();
        }
        state.streaming = true;
        $('sendBtn').textContent = '停止';
        resetTasks();
        setStatus('运行中', 'running');

        appendMessage('user', text);
        var ai = appendMessage('assistant', '');
        ai.wrapper.classList.add('typing');
        state.currentAi = ai;

        (async function () {
            if (!state.activeConversationId) {
                var conversation = await api('/api/chat/conversations', {
                    method: 'POST',
                    body: JSON.stringify({ title: text })
                });
                state.activeConversationId = conversation.id;
                await loadConversations();
            }
            await openStream(text, ai);
        })().catch(function (error) {
            if (String(error.message) !== 'unauthorized') {
                ai.content.innerHTML = '<span class="error">' + escapeHtml(error.message) + '</span>';
                finishStream(ai, '错误', 'error');
            }
        });
    }

    async function openStream(text, ai) {
        var encodedLength = encodeURIComponent(text).length;
        if (encodedLength > 1500) {
            await openFetchStream(text, ai);
        } else {
            openEventSource(text, ai);
        }
    }

    function openEventSource(text, ai) {
        var url = '/api/chat/stream?conversationId=' + encodeURIComponent(state.activeConversationId) +
            '&message=' + encodeURIComponent(text) +
            '&agentId=' + encodeURIComponent($('agentSelect').value || 'general') +
            '&token=' + encodeURIComponent(state.token || token());
        var es = new EventSource(url);
        state.eventSource = es;
        ['connected', 'token', 'thinking', 'progress', 'step', 'tool_call', 'complete', 'error'].forEach(function (type) {
            es.addEventListener(type, function (event) {
                var data = {};
                try {
                    data = event.data ? JSON.parse(event.data) : {};
                } catch (ignored) {
                    data = {};
                }
                handleStreamEvent(type, data, ai, function () { es.close(); });
            });
        });
    }

    async function openFetchStream(text, ai) {
        var controller = new AbortController();
        state.abortController = controller;
        var response = await fetch('/api/chat/stream', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
                'X-ChatNext-Token': state.token || token()
            },
            body: JSON.stringify({
                conversationId: state.activeConversationId,
                message: text,
                agentId: $('agentSelect').value || 'general'
            }),
            signal: controller.signal
        });
        if (!response.ok) {
            throw new Error(await response.text());
        }
        var reader = response.body.getReader();
        var decoder = new TextDecoder();
        var buffer = '';
        while (true) {
            var chunk = await reader.read();
            if (chunk.done) {
                break;
            }
            buffer += decoder.decode(chunk.value, { stream: true });
            var idx;
            while ((idx = buffer.indexOf('\n\n')) >= 0) {
                var block = buffer.substring(0, idx);
                buffer = buffer.substring(idx + 2);
                handleSseBlock(block, ai, function () { controller.abort(); });
            }
        }
    }

    function handleSseBlock(block, ai, close) {
        var type = 'message';
        var dataLines = [];
        block.split('\n').forEach(function (line) {
            if (line.indexOf('event:') === 0) {
                type = line.substring(6).trim();
            } else if (line.indexOf('data:') === 0) {
                dataLines.push(line.substring(5).trim());
            }
        });
        if (!dataLines.length) {
            return;
        }
        var data = {};
        try {
            data = JSON.parse(dataLines.join('\n'));
        } catch (ignored) {
            return;
        }
        handleStreamEvent(type, data, ai, close);
    }

    function handleStreamEvent(type, data, ai, close) {
        if (type === 'connected') {
            if (data.conversationId && data.conversationId !== state.activeConversationId) {
                state.activeConversationId = data.conversationId;
                loadConversations().catch(function () {});
            }
        } else if (type === 'token') {
            ai.raw += data.text || '';
            ai.content.innerHTML = renderMarkdown(ai.raw);
            scrollToBottom();
        } else if (type === 'thinking') {
            ai.thinkingRaw += data.text || '';
            ai.thinking.style.display = 'block';
            ai.thinking.textContent = ai.thinkingRaw;
            scrollToBottom();
        } else if (type === 'progress') {
            setStatus(data.text || '运行中', 'running');
        } else if (type === 'step') {
            upsertTask(data.id || data.title, data.title || '步骤', data.status || 'running', '');
        } else if (type === 'tool_call') {
            applyToolTask(data);
        } else if (type === 'complete') {
            if (data.content && !ai.raw) {
                ai.raw = data.content;
                ai.content.innerHTML = renderMarkdown(ai.raw);
            }
            close();
            finishStream(ai, data.stopped ? '已停止' : '完成', data.stopped ? 'idle' : 'done');
            scrollToBottom();
        } else if (type === 'error') {
            var message = data.message || '连接中断';
            if (!ai.raw) {
                ai.content.innerHTML = '<span class="error">' + escapeHtml(message) + '</span>';
            }
            close();
            finishStream(ai, '错误', 'error');
        }
    }

    function stopStream() {
        var conversationId = state.activeConversationId;
        if (state.eventSource) {
            state.eventSource.close();
        }
        if (state.abortController) {
            state.abortController.abort();
        }
        if (conversationId) {
            api('/api/chat/stop', {
                method: 'POST',
                body: JSON.stringify({ conversationId: conversationId })
            }).catch(function () {});
        }
        if (state.currentAi) {
            state.currentAi.wrapper.classList.remove('typing');
        }
        state.streaming = false;
        state.eventSource = null;
        state.abortController = null;
        state.currentAi = null;
        $('sendBtn').textContent = '发送';
        setStatus('已停止', 'idle');
    }

    function showTokenModal() {
        $('tokenModal').classList.remove('hidden');
        $('tokenInput').value = state.token || token() || '';
        setTimeout(function () { $('tokenInput').focus(); }, 50);
    }

    function hideTokenModal() {
        $('tokenModal').classList.add('hidden');
    }

    async function saveToken() {
        var value = $('tokenInput').value.trim();
        if (!value) {
            return;
        }
        setToken(value);
        hideTokenModal();
        await boot();
    }

    async function loadSettings() {
        state.settings = await api('/api/chat/settings/llm');
        updateModelBadge();
        return state.settings;
    }

    function fillSettingsForm() {
        if (!state.settings) {
            return;
        }
        $('cfgToken').value = state.token || token() || '';
        $('cfgProvider').value = state.settings.provider || 'ollama';
        $('cfgBaseUrl').value = state.settings.baseUrl || '';
        $('cfgModel').value = state.settings.model || '';
        $('cfgApiKey').value = '';
        $('cfgApiKey').placeholder = state.settings.hasApiKey ? '已保存，留空表示不修改' : 'sk-...';
        $('cfgTemperature').value = state.settings.temperature == null ? 0.2 : state.settings.temperature;
    }

    function openSettings() {
        loadSettings().then(function () {
            fillSettingsForm();
            $('cfgStatus').textContent = '';
            $('cfgStatus').className = 'form-status';
            $('settingsModal').classList.remove('hidden');
        }).catch(function () {
            showTokenModal();
        });
    }

    function closeModal(id) {
        $(id).classList.add('hidden');
    }

    function settingsPayload() {
        return {
            provider: $('cfgProvider').value,
            baseUrl: $('cfgBaseUrl').value.trim(),
            apiKey: $('cfgApiKey').value.trim(),
            model: $('cfgModel').value.trim(),
            temperature: Number($('cfgTemperature').value || 0.2)
        };
    }

    async function saveSettings() {
        var cfgStatus = $('cfgStatus');
        try {
            var newToken = $('cfgToken').value.trim();
            if (newToken && newToken !== (state.token || token())) {
                setToken(newToken);
            }
            state.settings = await api('/api/chat/settings/llm', {
                method: 'PUT',
                body: JSON.stringify(settingsPayload())
            });
            fillSettingsForm();
            updateModelBadge();
            cfgStatus.textContent = '已保存';
            cfgStatus.className = 'form-status ok';
        } catch (error) {
            cfgStatus.textContent = error.message;
            cfgStatus.className = 'form-status err';
        }
    }

    async function testLlm() {
        var cfgStatus = $('cfgStatus');
        cfgStatus.textContent = '正在测试…';
        cfgStatus.className = 'form-status';
        try {
            var result = await api('/api/chat/settings/llm/test', {
                method: 'POST',
                body: JSON.stringify(settingsPayload())
            });
            cfgStatus.textContent = result.ok ? '连接成功' : ('连接失败：' + (result.message || ''));
            cfgStatus.className = 'form-status ' + (result.ok ? 'ok' : 'err');
        } catch (error) {
            cfgStatus.textContent = '连接失败：' + error.message;
            cfgStatus.className = 'form-status err';
        }
    }

    /* ---------------- @ mention ---------------- */

    var mentionContext = null;

    function hideMentionMenu() {
        mentionContext = null;
        $('mentionMenu').classList.add('hidden');
    }

    function updateMentionMenu() {
        var input = $('input');
        var value = input.value;
        var caret = input.selectionStart == null ? value.length : input.selectionStart;
        var before = value.substring(0, caret);
        var match = /(^|\s)@([^\s@]*)$/.exec(before);
        if (!match || !state.agents.length) {
            hideMentionMenu();
            return;
        }
        var query = match[2].toLowerCase();
        var matches = state.agents.filter(function (agent) {
            return agent.name.toLowerCase().indexOf(query) >= 0 || agent.id.toLowerCase().indexOf(query) >= 0;
        });
        if (!matches.length) {
            hideMentionMenu();
            return;
        }
        var start = caret - match[2].length - 1;
        mentionContext = { start: start, end: caret };
        var menu = $('mentionMenu');
        menu.innerHTML = '';
        matches.forEach(function (agent) {
            var item = document.createElement('div');
            item.className = 'mention-item';
            var strong = document.createElement('strong');
            strong.textContent = '@' + agent.name;
            var span = document.createElement('span');
            span.textContent = agent.description;
            item.appendChild(strong);
            item.appendChild(span);
            item.addEventListener('mousedown', function (event) {
                event.preventDefault();
                applyMention(agent, start, caret);
            });
            menu.appendChild(item);
        });
        menu.classList.remove('hidden');
    }

    function applyMention(agent, start, end) {
        var input = $('input');
        var value = input.value;
        var prefix = value.substring(0, start) + '@' + agent.name + ' ';
        var suffix = value.substring(end).replace(/^\s+/, '');
        input.value = prefix + suffix;
        $('agentSelect').value = agent.id;
        hideMentionMenu();
        input.focus();
        input.selectionStart = input.selectionEnd = prefix.length;
    }

    /* ---------------- boot ---------------- */

    function bootstrapTokenFromUrl() {
        try {
            var params = new URLSearchParams(window.location.search);
            var fromUrl = params.get('token');
            if (fromUrl) {
                setToken(fromUrl);
                params.delete('token');
                var query = params.toString();
                window.history.replaceState(null, '', window.location.pathname + (query ? '?' + query : ''));
            }
        } catch (ignored) {
            // URLSearchParams is available in every supported browser.
        }
    }

    function bind() {
        $('newChatBtn').addEventListener('click', function () { newConversation().catch(handleError); });
        $('sendBtn').addEventListener('click', function () {
            if (state.streaming) {
                stopStream();
            } else {
                sendMessage();
            }
        });
        $('input').addEventListener('keydown', function (event) {
            if (event.key === 'Escape') {
                hideMentionMenu();
                return;
            }
            if (event.key === 'Enter' && !event.shiftKey) {
                if (mentionContext && !$('mentionMenu').classList.contains('hidden')) {
                    var first = $('mentionMenu').querySelector('.mention-item');
                    if (first) {
                        event.preventDefault();
                        first.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }));
                        return;
                    }
                }
                event.preventDefault();
                if (!state.streaming) {
                    sendMessage();
                }
            }
        });
        $('input').addEventListener('input', function () {
            var input = $('input');
            input.style.height = 'auto';
            input.style.height = Math.min(input.scrollHeight, 180) + 'px';
            updateMentionMenu();
        });
        $('input').addEventListener('blur', function () {
            setTimeout(hideMentionMenu, 120);
        });
        $('settingsBtn').addEventListener('click', openSettings);
        $('settingsBtnTop').addEventListener('click', openSettings);
        $('trashBtn').addEventListener('click', function () {
            state.showTrash = !state.showTrash;
            this.textContent = state.showTrash ? '返回会话' : '回收站';
            loadConversations().catch(handleError);
        });
        var searchTimer = null;
        $('conversationSearch').addEventListener('input', function () {
            var value = this.value;
            clearTimeout(searchTimer);
            searchTimer = setTimeout(function () {
                state.searchQuery = value.trim();
                loadConversations().catch(handleError);
            }, 300);
        });
        $('modelSelect').addEventListener('change', function () {
            switchModel(this.value).catch(handleError);
        });
        $('saveTokenBtn').addEventListener('click', function () { saveToken().catch(handleError); });
        $('tokenInput').addEventListener('keydown', function (event) {
            if (event.key === 'Enter') {
                event.preventDefault();
                saveToken().catch(handleError);
            }
        });
        $('saveLlmBtn').addEventListener('click', saveSettings);
        $('testLlmBtn').addEventListener('click', testLlm);
        document.querySelectorAll('[data-close]').forEach(function (button) {
            button.addEventListener('click', function () { closeModal(button.getAttribute('data-close')); });
        });
        $('cfgProvider').addEventListener('change', function () {
            var base = $('cfgBaseUrl');
            if (!base.value || base.value === 'http://localhost:11434/v1' || base.value === 'https://api.openai.com/v1') {
                base.value = $('cfgProvider').value === 'ollama'
                    ? 'http://localhost:11434/v1'
                    : 'https://api.openai.com/v1';
            }
        });
        document.querySelectorAll('.card[data-prompt]').forEach(function (card) {
            card.addEventListener('click', function () {
                $('input').value = card.getAttribute('data-prompt');
                $('input').focus();
            });
        });
    }

    function handleError(error) {
        console.error(error);
        setStatus(error.message || '操作失败', 'error');
    }

    async function loadVersion() {
        var el = $('appVersion');
        if (!el) {
            return;
        }
        try {
            var health = await api('/api/chat/health');
            if (health && health.version && health.version !== 'dev') {
                el.textContent = health.version;
            }
        } catch (error) {
            // 保留静态回退版本号
        }
    }

    async function boot() {
        if (!token()) {
            showTokenModal();
            return;
        }
        state.token = token();
        try {
            var results = await Promise.all([
                api('/api/chat/agents'),
                api('/api/chat/tools'),
                loadSettings(),
                loadConversations(),
                loadModels()
            ]);
            state.agents = results[0];
            state.tools = results[1];
            renderAgents();
            renderTools();
            updateModelBadge();
            resetTasks();
            loadVersion();
            if (state.conversations.length) {
                state.activeConversationId = state.conversations[0].id;
                renderConversations();
                selectConversation(state.activeConversationId).catch(function () {});
            }
        } catch (error) {
            if (String(error.message).indexOf('unauthorized') < 0) {
                handleError(error);
            }
        }
    }

    bootstrapTokenFromUrl();
    bind();
    boot();
})();
