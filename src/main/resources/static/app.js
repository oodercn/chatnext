(function () {
    'use strict';

    var state = {
        token: '',
        conversations: [],
        agents: [],
        tools: [],
        settings: null,
        activeConversationId: '',
        eventSource: null,
        streaming: false,
        tasks: new Map()
    };

    function $(id) { return document.getElementById(id); }

    function token() {
        return localStorage.getItem('chatnext.token') || '';
    }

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
        var container = $('messages');
        container.innerHTML = '';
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
            empty.textContent = '还没有会话';
            list.appendChild(empty);
            return;
        }
        state.conversations.forEach(function (conversation) {
            var item = document.createElement('div');
            item.className = 'conversation-item' + (conversation.id === state.activeConversationId ? ' active' : '');
            item.textContent = conversation.title || '未命名会话';
            item.title = conversation.title || '';
            item.addEventListener('click', function () { selectConversation(conversation.id); });
            list.appendChild(item);
        });
    }

    async function loadConversations() {
        state.conversations = await api('/api/chat/conversations');
        renderConversations();
    }

    async function selectConversation(id) {
        if (state.streaming) {
            return;
        }
        state.activeConversationId = id;
        renderConversations();
        clearMessages();
        var messages = await api('/api/chat/conversations/' + encodeURIComponent(id) + '/messages');
        if (!messages.length) {
            appendMessage('assistant', '这是一个新会话。输入消息开始。');
            return;
        }
        messages.forEach(function (message) {
            appendMessage(message.role === 'user' ? 'user' : 'assistant', message.content);
        });
        setStatus('空闲', 'idle');
    }

    async function newConversation() {
        if (state.streaming) {
            return;
        }
        var conversation = await api('/api/chat/conversations', {
            method: 'POST',
            body: JSON.stringify({ title: 'New conversation' })
        });
        state.activeConversationId = conversation.id;
        await loadConversations();
        clearMessages();
        appendMessage('assistant', '新会话已创建。输入消息开始，或从右侧查看工具。');
        setStatus('空闲', 'idle');
    }

    function resetTasks() {
        state.tasks.clear();
        $('taskList').innerHTML = '';
    }

    function upsertTask(id, title, status, meta) {
        var key = String(id);
        var el = state.tasks.get(key);
        if (!el) {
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
        if (!state.settings) {
            $('modelBadge').textContent = '未配置模型';
            return;
        }
        $('modelBadge').textContent = state.settings.provider + ' · ' + state.settings.model;
    }

    function finishStream(ai, statusText, statusKind) {
        if (!ai) {
            return;
        }
        ai.wrapper.classList.remove('typing');
        state.streaming = false;
        state.eventSource = null;
        $('sendBtn').textContent = '发送';
        setStatus(statusText, statusKind);
        loadConversations().catch(function () {});
    }

    function sendMessage() {
        var input = $('input');
        var text = input.value.trim();
        if (!text || state.streaming) {
            return;
        }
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

        (async function () {
            if (!state.activeConversationId) {
                var conversation = await api('/api/chat/conversations', {
                    method: 'POST',
                    body: JSON.stringify({ title: text })
                });
                state.activeConversationId = conversation.id;
                await loadConversations();
            }
            openStream(text, ai);
        })().catch(function (error) {
            ai.content.innerHTML = '<span class="error">' + escapeHtml(error.message) + '</span>';
            finishStream(ai, '错误', 'error');
        });
    }

    function openStream(text, ai) {
        var url = '/api/chat/stream?conversationId=' + encodeURIComponent(state.activeConversationId) +
            '&message=' + encodeURIComponent(text) +
            '&agentId=' + encodeURIComponent($('agentSelect').value || 'general') +
            '&token=' + encodeURIComponent(state.token || token());
        var es = new EventSource(url);
        state.eventSource = es;

        es.addEventListener('connected', function (event) {
            var data = JSON.parse(event.data);
            if (data.conversationId && data.conversationId !== state.activeConversationId) {
                state.activeConversationId = data.conversationId;
                loadConversations().catch(function () {});
            }
        });

        es.addEventListener('token', function (event) {
            var data = JSON.parse(event.data);
            ai.raw += data.text || '';
            ai.content.innerHTML = renderMarkdown(ai.raw);
            scrollToBottom();
        });

        es.addEventListener('thinking', function (event) {
            var data = JSON.parse(event.data);
            ai.thinkingRaw += data.text || '';
            ai.thinking.style.display = 'block';
            ai.thinking.textContent = ai.thinkingRaw;
            scrollToBottom();
        });

        es.addEventListener('step', function (event) {
            var data = JSON.parse(event.data);
            upsertTask(data.id || data.title, data.title || '步骤', data.status || 'running', '');
        });

        es.addEventListener('tool_call', function (event) {
            var data = JSON.parse(event.data);
            var title = '工具 ' + (data.name || '');
            var meta = '';
            if (data.arguments) {
                meta += '参数: ' + data.arguments + '\n';
            }
            if (data.result) {
                meta += '结果: ' + data.result;
            }
            var status = data.status === 'error' ? 'error' : (data.status === 'running' ? 'running' : 'done');
            upsertTask('tool-' + (data.id || data.name), title, status, meta);
        });

        es.addEventListener('complete', function (event) {
            var data = JSON.parse(event.data);
            if (data.content && !ai.raw) {
                ai.raw = data.content;
                ai.content.innerHTML = renderMarkdown(ai.raw);
            }
            es.close();
            finishStream(ai, '完成', 'done');
            scrollToBottom();
        });

        es.addEventListener('error', function (event) {
            if (!state.streaming) {
                return;
            }
            var message = '连接中断';
            try {
                if (event.data) {
                    message = JSON.parse(event.data).message || message;
                }
            } catch (ignored) {
                // keep default message
            }
            if (!ai.raw) {
                ai.content.innerHTML = '<span class="error">' + escapeHtml(message) + '</span>';
            }
            es.close();
            finishStream(ai, '错误', 'error');
        });
    }

    function stopStream() {
        if (state.eventSource) {
            state.eventSource.close();
        }
        state.streaming = false;
        state.eventSource = null;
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
        }).catch(function (error) {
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
            if (event.key === 'Enter' && !event.shiftKey) {
                event.preventDefault();
                if (state.streaming) {
                    return;
                }
                sendMessage();
            }
        });
        $('input').addEventListener('input', function () {
            var input = $('input');
            input.style.height = 'auto';
            input.style.height = Math.min(input.scrollHeight, 180) + 'px';
        });
        $('settingsBtn').addEventListener('click', openSettings);
        $('settingsBtnTop').addEventListener('click', openSettings);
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
                loadConversations()
            ]);
            state.agents = results[0];
            state.tools = results[1];
            renderAgents();
            renderTools();
            updateModelBadge();
            if (!state.activeConversationId && state.conversations.length) {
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
