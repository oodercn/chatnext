(function () {
    'use strict';

    var TOKEN_KEY = 'chatnext.token';
    var state = { providers: [], models: [], agents: [], bindings: [] };

    function $(id) { return document.getElementById(id); }

    function escapeHtml(value) {
        return String(value == null ? '' : value)
            .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

    function token() {
        var params = new URLSearchParams(location.search);
        var fromUrl = params.get('token');
        if (fromUrl) {
            localStorage.setItem(TOKEN_KEY, fromUrl);
        }
        return localStorage.getItem(TOKEN_KEY) || '';
    }

    function showTokenBar(show) {
        $('tokenBar').classList.toggle('show', !!show);
    }

    function setMsg(id, text, kind) {
        var el = $(id);
        el.textContent = text || '';
        el.className = 'msg' + (kind ? ' ' + kind : '');
    }

    async function api(path, options) {
        var opts = options || {};
        var headers = Object.assign({}, opts.headers || {});
        headers['X-ChatNext-Token'] = token();
        if (opts.body && !headers['Content-Type']) {
            headers['Content-Type'] = 'application/json';
        }
        var response = await fetch(path, Object.assign({}, opts, { headers: headers }));
        if (response.status === 401) {
            showTokenBar(true);
            throw new Error('未授权，请先填写访问令牌');
        }
        var text = await response.text();
        if (!response.ok) {
            throw new Error(text || ('HTTP ' + response.status));
        }
        return text ? JSON.parse(text) : null;
    }

    function providerName(id) {
        for (var i = 0; i < state.providers.length; i++) {
            if (state.providers[i].id === id) {
                return state.providers[i].name;
            }
        }
        return id || '';
    }

    async function loadAll() {
        if (!token()) {
            showTokenBar(true);
            return;
        }
        try {
            var results = await Promise.all([
                api('/api/chat/llm/providers'),
                api('/api/chat/llm/models'),
                api('/api/chat/agents'),
                api('/api/chat/llm/agents')
            ]);
            state.providers = results[0].providers || [];
            state.models = results[1].models || [];
            state.agents = results[2] || [];
            state.bindings = results[3].bindings || [];
            showTokenBar(false);
            renderProviders();
            renderModels();
            renderAgents();
        } catch (error) {
            setMsg('providerMsg', error.message, 'error');
        }
    }

    function renderProviders() {
        var rows = $('providerRows');
        if (!state.providers.length) {
            rows.innerHTML = '<tr><td colspan="6" class="muted">暂无供应商</td></tr>';
        } else {
            rows.innerHTML = state.providers.map(function (item) {
                return '<tr>' +
                    '<td>' + escapeHtml(item.name) + '</td>' +
                    '<td>' + escapeHtml(item.type) + '</td>' +
                    '<td>' + escapeHtml(item.baseUrl) + '</td>' +
                    '<td>' + (item.hasApiKey ? '已配置' : '<span class="muted">无</span>') + '</td>' +
                    '<td>' + (item.enabled ? '是' : '否') + '</td>' +
                    '<td class="actions">' +
                    '<button data-edit-provider="' + escapeHtml(item.id) + '">编辑</button> ' +
                    '<button class="danger" data-delete-provider="' + escapeHtml(item.id) + '">删除</button>' +
                    '</td></tr>';
            }).join('');
        }

        var select = $('modelProvider');
        select.innerHTML = state.providers.map(function (item) {
            return '<option value="' + escapeHtml(item.id) + '">' + escapeHtml(item.name) + '</option>';
        }).join('');
    }

    function renderModels() {
        var rows = $('modelRows');
        if (!state.models.length) {
            rows.innerHTML = '<tr><td colspan="7" class="muted">暂无模型</td></tr>';
            return;
        }
        rows.innerHTML = state.models.map(function (item) {
            return '<tr>' +
                '<td>' + escapeHtml(item.displayName || item.name) + '</td>' +
                '<td>' + escapeHtml(item.name) + '</td>' +
                '<td>' + escapeHtml(providerName(item.providerId)) + '</td>' +
                '<td>' + escapeHtml(item.temperature) + '</td>' +
                '<td>' + escapeHtml(item.maxTokens) + '</td>' +
                '<td>' + (item.enabled ? '是' : '否') + '</td>' +
                '<td class="actions">' +
                '<button data-test-model="' + escapeHtml(item.id) + '">测试</button> ' +
                '<button data-edit-model="' + escapeHtml(item.id) + '">编辑</button> ' +
                '<button class="danger" data-delete-model="' + escapeHtml(item.id) + '">删除</button>' +
                '</td></tr>';
        }).join('');
    }

    function renderAgents() {
        var rows = $('agentRows');
        var bindingOf = {};
        state.bindings.forEach(function (item) { bindingOf[item.agentId] = item.modelId; });
        if (!state.agents.length) {
            rows.innerHTML = '<tr><td colspan="3" class="muted">暂无智能体</td></tr>';
            return;
        }
        rows.innerHTML = state.agents.map(function (agent) {
            var current = bindingOf[agent.id] || '';
            var options = '<option value="">跟随默认</option>' + state.models
                .filter(function (model) { return model.enabled; })
                .map(function (model) {
                    var selected = model.id === current ? ' selected' : '';
                    return '<option value="' + escapeHtml(model.id) + '"' + selected + '>' +
                        escapeHtml(model.displayName || model.name) + '</option>';
                }).join('');
            return '<tr>' +
                '<td>' + escapeHtml(agent.name || agent.id) + '</td>' +
                '<td class="muted">' + escapeHtml(agent.description || '') + '</td>' +
                '<td><select data-bind-agent="' + escapeHtml(agent.id) + '">' + options + '</select></td>' +
                '</tr>';
        }).join('');
    }

    function resetProviderForm() {
        $('providerId').value = '';
        $('providerName').value = '';
        $('providerBaseUrl').value = '';
        $('providerApiKey').value = '';
        $('providerEnabled').checked = true;
        $('providerSubmit').textContent = '新增供应商';
    }

    function resetModelForm() {
        $('modelId').value = '';
        $('modelName').value = '';
        $('modelDisplayName').value = '';
        $('modelTemperature').value = '0.2';
        $('modelMaxTokens').value = '2048';
        $('modelEnabled').checked = true;
        $('modelSubmit').textContent = '新增模型';
    }

    function fillProvider(id) {
        var item = state.providers.find(function (p) { return p.id === id; });
        if (!item) return;
        $('providerId').value = item.id;
        $('providerName').value = item.name;
        $('providerType').value = item.type;
        $('providerBaseUrl').value = item.baseUrl;
        $('providerApiKey').value = '';
        $('providerEnabled').checked = !!item.enabled;
        $('providerSubmit').textContent = '保存供应商';
    }

    function fillModel(id) {
        var item = state.models.find(function (m) { return m.id === id; });
        if (!item) return;
        $('modelId').value = item.id;
        $('modelProvider').value = item.providerId;
        $('modelName').value = item.name;
        $('modelDisplayName').value = item.displayName || '';
        $('modelTemperature').value = item.temperature;
        $('modelMaxTokens').value = item.maxTokens;
        $('modelEnabled').checked = !!item.enabled;
        $('modelSubmit').textContent = '保存模型';
    }

    async function submitProvider(event) {
        event.preventDefault();
        var id = $('providerId').value;
        var payload = {
            name: $('providerName').value.trim(),
            type: $('providerType').value,
            baseUrl: $('providerBaseUrl').value.trim(),
            enabled: $('providerEnabled').checked
        };
        var key = $('providerApiKey').value;
        if (key) {
            payload.apiKey = key;
        }
        try {
            if (id) {
                await api('/api/chat/llm/providers/' + encodeURIComponent(id), { method: 'PUT', body: JSON.stringify(payload) });
            } else {
                await api('/api/chat/llm/providers', { method: 'POST', body: JSON.stringify(payload) });
            }
            setMsg('providerMsg', '已保存', 'ok');
            resetProviderForm();
            await loadAll();
        } catch (error) {
            setMsg('providerMsg', error.message, 'error');
        }
    }

    async function submitModel(event) {
        event.preventDefault();
        var id = $('modelId').value;
        var payload = {
            providerId: $('modelProvider').value,
            name: $('modelName').value.trim(),
            displayName: $('modelDisplayName').value.trim(),
            temperature: Number($('modelTemperature').value),
            maxTokens: Number($('modelMaxTokens').value),
            enabled: $('modelEnabled').checked
        };
        try {
            if (id) {
                await api('/api/chat/llm/models/' + encodeURIComponent(id), { method: 'PUT', body: JSON.stringify(payload) });
            } else {
                await api('/api/chat/llm/models', { method: 'POST', body: JSON.stringify(payload) });
            }
            setMsg('modelMsg', '已保存', 'ok');
            resetModelForm();
            await loadAll();
        } catch (error) {
            setMsg('modelMsg', error.message, 'error');
        }
    }

    async function deleteProvider(id) {
        if (!confirm('删除供应商会同时影响其下模型，继续？')) return;
        try {
            await api('/api/chat/llm/providers/' + encodeURIComponent(id), { method: 'DELETE' });
            setMsg('providerMsg', '已删除', 'ok');
            await loadAll();
        } catch (error) {
            setMsg('providerMsg', error.message, 'error');
        }
    }

    async function deleteModel(id) {
        if (!confirm('确认删除该模型？')) return;
        try {
            await api('/api/chat/llm/models/' + encodeURIComponent(id), { method: 'DELETE' });
            setMsg('modelMsg', '已删除', 'ok');
            await loadAll();
        } catch (error) {
            setMsg('modelMsg', error.message, 'error');
        }
    }

    async function testModel(id) {
        setMsg('modelMsg', '测试中…');
        try {
            var result = await api('/api/chat/llm/models/' + encodeURIComponent(id) + '/test', { method: 'POST' });
            setMsg('modelMsg', (result.ok ? '连接正常：' : '连接失败：') + (result.message || ''), result.ok ? 'ok' : 'error');
        } catch (error) {
            setMsg('modelMsg', error.message, 'error');
        }
    }

    async function bindAgent(agentId, modelId) {
        try {
            await api('/api/chat/llm/agents/' + encodeURIComponent(agentId), {
                method: 'PUT',
                body: JSON.stringify({ modelId: modelId })
            });
            setMsg('agentMsg', modelId ? '已绑定' : '已改为跟随默认', 'ok');
        } catch (error) {
            setMsg('agentMsg', error.message, 'error');
        }
    }

    function bind() {
        $('providerForm').addEventListener('submit', submitProvider);
        $('modelForm').addEventListener('submit', submitModel);
        $('providerReset').addEventListener('click', function () { resetProviderForm(); setMsg('providerMsg', ''); });
        $('modelReset').addEventListener('click', function () { resetModelForm(); setMsg('modelMsg', ''); });
        $('tokenSave').addEventListener('click', function () {
            var value = $('tokenInput').value.trim();
            if (value) {
                localStorage.setItem(TOKEN_KEY, value);
                loadAll();
            }
        });

        document.addEventListener('click', function (event) {
            var target = event.target;
            if (!(target instanceof HTMLElement)) return;
            var providerEdit = target.getAttribute('data-edit-provider');
            if (providerEdit) { fillProvider(providerEdit); return; }
            var providerDelete = target.getAttribute('data-delete-provider');
            if (providerDelete) { deleteProvider(providerDelete); return; }
            var modelEdit = target.getAttribute('data-edit-model');
            if (modelEdit) { fillModel(modelEdit); return; }
            var modelDelete = target.getAttribute('data-delete-model');
            if (modelDelete) { deleteModel(modelDelete); return; }
            var modelTest = target.getAttribute('data-test-model');
            if (modelTest) { testModel(modelTest); }
        });

        document.addEventListener('change', function (event) {
            var target = event.target;
            if (target instanceof HTMLSelectElement && target.getAttribute('data-bind-agent')) {
                bindAgent(target.getAttribute('data-bind-agent'), target.value);
            }
        });
    }

    bind();
    loadAll();
})();
