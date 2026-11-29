/**
 * ooderNexus 工程上下文（P0-1 · 2026-10-31）
 *
 * 目标：把「当前工程」变成前端**唯一变量**，并对**所有同源请求**注入作用域头：
 *   - `X-Project-Id` ← 当前工程
 *   - `X-Tenant-Id`  ← 当前租户
 *
 * 取值优先级（逐字段）：
 *   1. URL 查询参数 `?project=` / `?projectId=` / `?tenant=`（并会持久化，跨页保持）
 *   2. localStorage `ooder.project` / `ooder.tenant`
 *   3. 空 ⇒ **不发头**（后端按既有缺省口径处理：default/default，完全向后兼容）
 *
 * 注入方式：
 *   - 包装 `window.fetch`（同源才注入；调用方已显式给出的同名头不覆盖）
 *   - 包装 `XMLHttpRequest.open/send/setRequestHeader`（同上；仅补齐调用方未设置的）
 *   - `EventSource` 不能带自定义头 ⇒ 用 {@link ProjectContext#applyToUrl} 把作用域拼进查询串
 *
 * 不做什么：
 *   - 不判断业务权限、不改请求体、不跨域注入（跨域会触发预检，且沙箱令牌只在服务端）
 *   - 不强制 selected 有效：非法名（非 `[A-Za-z0-9_-]{1,32}`）一律忽略，交给后端二次校验
 */
(function (global) {
    'use strict';

    var KEY_TENANT = 'ooder.tenant';
    var KEY_PROJECT = 'ooder.project';
    var HEADER_TENANT = 'X-Tenant-Id';
    var HEADER_PROJECT = 'X-Project-Id';
    var NAME_RE = /^[A-Za-z0-9_-]{1,32}$/;

    var state = { tenant: '', project: '', source: 'none' };

    function warn(msg) {
        try { console.warn('[ProjectContext] ' + msg); } catch (e) { /* ignore */ }
    }

    function readStore(key) {
        try { return global.localStorage.getItem(key) || ''; } catch (e) { return ''; }
    }

    function writeStore(key, value) {
        try {
            if (value) {
                global.localStorage.setItem(key, value);
            } else {
                global.localStorage.removeItem(key);
            }
        } catch (e) { /* 隐私模式等：忽略，会话内仍生效 */ }
    }

    function queryParam(name) {
        try {
            var m = new RegExp('[?&]' + name + '=([^&]*)').exec((global.location && global.location.search) || '');
            return m ? decodeURIComponent(m[1].replace(/\+/g, ' ')) : '';
        } catch (e) { return ''; }
    }

    function valid(name) {
        return typeof name === 'string' && NAME_RE.test(name);
    }

    /** 同源判定：相对路径 / 同 host / 同 origin 为真；`//host/x` 与跨域为假。 */
    function isSameOrigin(url) {
        if (!url) return true;
        var u = String(url);
        if (u.charAt(0) === '/' && u.charAt(1) !== '/') return true;
        if (!global.URL || !global.location) return false;
        try {
            return new global.URL(u, global.location.href).origin === global.location.origin;
        } catch (e) { return false; }
    }

    /** 当前应注入的作用域头（空工程/空租户 ⇒ 不返回该项）。 */
    function headers() {
        var out = {};
        if (state.tenant) out[HEADER_TENANT] = state.tenant;
        if (state.project) out[HEADER_PROJECT] = state.project;
        return out;
    }

    /**
     * 解析当前工程：URL 优先（并持久化），其后 localStorage。
     * @returns {{tenant:string, project:string, source:string}}
     */
    function resolve() {
        var urlTenant = queryParam('tenant');
        var urlProject = queryParam('project') || queryParam('projectId');
        var fromUrl = 0;

        var tenant = state.tenant;
        var project = state.project;

        if (valid(urlTenant)) { tenant = urlTenant; writeStore(KEY_TENANT, tenant); fromUrl = 1; }
        if (valid(urlProject)) { project = urlProject; writeStore(KEY_PROJECT, project); fromUrl = 1; }

        if (!fromUrl) {
            if (!tenant) tenant = readStore(KEY_TENANT);
            if (!project) project = readStore(KEY_PROJECT);
        }

        state.tenant = valid(tenant) ? tenant : '';
        state.project = valid(project) ? project : '';
        state.source = fromUrl ? 'url' : ((state.tenant || state.project) ? 'storage' : 'none');
        return { tenant: state.tenant, project: state.project, source: state.source };
    }

    /**
     * 设置当前工程（并持久化）。传空串 = 清除。
     * @param {string} project 工程名（`[A-Za-z0-9_-]{1,32}`）
     * @param {string} [tenant] 租户名；不传则保持当前租户
     */
    function set(project, tenant) {
        var p = valid(project) ? project : '';
        var t = (tenant === undefined || tenant === null)
            ? state.tenant
            : (valid(tenant) ? tenant : '');
        state.project = p;
        state.tenant = t;
        state.source = (p || t) ? 'explicit' : 'none';
        writeStore(KEY_PROJECT, p);
        writeStore(KEY_TENANT, t);
        try {
            global.dispatchEvent(new global.CustomEvent('ooder:projectchange', {
                detail: { tenant: state.tenant, project: state.project, source: state.source }
            }));
        } catch (e) { /* 老浏览器无 CustomEvent 构造：忽略 */ }
        return { tenant: state.tenant, project: state.project, source: state.source };
    }

    function clear() {
        return set('', '');
    }

    /**
     * 把作用域拼到 URL 查询串（供 EventSource / 无法带头的场景使用）。
     * 非字符串、跨域、或已显式带 project 的 URL 原样返回。
     */
    function applyToUrl(url) {
        if (typeof url !== 'string' || !url) return url;
        if (!isSameOrigin(url)) return url;
        var add = [];
        var h = headers();
        if (h[HEADER_TENANT] && !new RegExp('[?&]tenant=').test(url)) {
            add.push('tenant=' + encodeURIComponent(h[HEADER_TENANT]));
        }
        if (h[HEADER_PROJECT] && !new RegExp('[?&]project(Id)?=').test(url)) {
            add.push('project=' + encodeURIComponent(h[HEADER_PROJECT]));
        }
        if (!add.length) return url;
        return url + (url.indexOf('?') >= 0 ? '&' : '?') + add.join('&');
    }

    /** 包装 fetch：同源请求补齐作用域头（调用方显式值优先）。 */
    function installFetch() {
        var nativeFetch = global.fetch;
        if (typeof nativeFetch !== 'function' || global.__ooderProjectFetchPatched) return;
        global.__ooderProjectFetchPatched = true;

        global.fetch = function (input, init) {
            try {
                var url = (typeof input === 'string') ? input : ((input && input.url) || '');
                if (isSameOrigin(url)) {
                    var h = headers();
                    if (h[HEADER_TENANT] || h[HEADER_PROJECT]) {
                        var opts = {};
                        var k;
                        if (init) { for (k in init) { if (Object.prototype.hasOwnProperty.call(init, k)) opts[k] = init[k]; } }
                        var raw = opts.headers || (input && typeof input === 'object' && input.headers) || undefined;
                        var merged = new global.Headers(raw || {});
                        for (k in h) {
                            if (!merged.has(k)) merged.set(k, h[k]);
                        }
                        opts.headers = merged;
                        if (!opts.credentials) opts.credentials = 'same-origin';
                        return nativeFetch.call(global, input, opts);
                    }
                }
            } catch (e) {
                warn('fetch 注入失败，按原样发起: ' + (e && e.message));
            }
            return nativeFetch.apply(global, arguments);
        };
    }

    /** 包装 XMLHttpRequest：仅补齐调用方未设置的作用域头（避免重复头）。 */
    function installXhr() {
        var XHR = global.XMLHttpRequest;
        var proto = XHR && XHR.prototype;
        if (!proto || global.__ooderProjectXhrPatched) return;
        global.__ooderProjectXhrPatched = true;

        var nativeOpen = proto.open;
        var nativeSend = proto.send;
        var nativeSetHeader = proto.setRequestHeader;

        proto.open = function (method, url) {
            this.__ooderUrl = url;
            return nativeOpen.apply(this, arguments);
        };

        proto.setRequestHeader = function (name) {
            try {
                this.__ooderSetHeaders = this.__ooderSetHeaders || {};
                this.__ooderSetHeaders[String(name).toLowerCase()] = 1;
            } catch (e) { /* ignore */ }
            return nativeSetHeader.apply(this, arguments);
        };

        proto.send = function () {
            try {
                if (isSameOrigin(this.__ooderUrl)) {
                    var h = headers();
                    for (var k in h) {
                        if (!(this.__ooderSetHeaders && this.__ooderSetHeaders[k.toLowerCase()])) {
                            nativeSetHeader.call(this, k, h[k]);
                        }
                    }
                }
            } catch (e) {
                warn('xhr 注入失败，按原样发起: ' + (e && e.message));
            }
            return nativeSend.apply(this, arguments);
        };
    }

    var ProjectContext = {
        version: '1.0.0',
        resolve: resolve,
        set: set,
        clear: clear,
        headers: headers,
        applyToUrl: applyToUrl,
        install: function () { installFetch(); installXhr(); },
        get: function () { return { tenant: state.tenant, project: state.project, source: state.source }; }
    };

    resolve();
    ProjectContext.install();

    global.ProjectContext = ProjectContext;
})(typeof window !== 'undefined' ? window : this);
