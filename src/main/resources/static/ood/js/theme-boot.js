/**
 * ★ 2026-10-13 主题统一引导（单点收口，消除"切页跳跃"）
 *
 * <p><b>唯一默认值来源</b>：{@code window.ood_ini.defaultTheme}（前端域配置；未设置时回落 {@code 'dark'}）。
 * 取值优先级：{@code localStorage['ood-theme']} &gt; {@code ood_ini.defaultTheme} &gt; {@code 'dark'}。</p>
 *
 * <p><b>必须在 {@code <head>} 内以同步 &lt;script src&gt; 引入</b>（先于主题 CSS 生效），否则仍会出现 FOUC。
 * 本脚本解决三处历史不一致：</p>
 * <ol>
 *   <li><b>默认值双源</b>：各页内联脚本硬编码 {@code 'dark'}，而 {@code ood.js} 的 {@code ood.ini.defaultTheme}
 *       曾是 {@code 'light'} 且无 localStorage 时按系统偏好覆盖 ⇒ 同一次加载内先 dark 后 light（视觉跳跃）。
 *       现统一走 {@code ood_ini.defaultTheme}，并把解析结果**回写 localStorage**，使随后加载的 {@code ood.js}
 *       读到同一值，彻底消除二次翻转。</li>
 *   <li><b>CSS 链接 id 双套</b>：页面模板用 {@code #theme-style}，而 {@code ood.js} 改的是
 *       {@code #appearance-style} ⇒ 二者只有其一被更新。本脚本**同时**更新两个 id（存在才改）。</li>
 *   <li><b>部分页面无引导</b>：直接引入本脚本即可，无需各自内联实现。</li>
 * </ol>
 */
(function () {
    'use strict';
    var KEY = 'ood-theme';
    var DOMAIN_DEFAULT = (window.ood_ini && window.ood_ini.defaultTheme) || 'dark';
    var theme = null;
    try { theme = localStorage.getItem(KEY); } catch (e) { /* 隐私模式下 localStorage 可能不可用 */ }
    if (!theme) theme = DOMAIN_DEFAULT;
    // ★ 回写：使后续加载的 ood.js 读到同一值，避免"系统偏好/默认值"二次覆盖造成翻转
    try { localStorage.setItem(KEY, theme); } catch (e) { }

    document.documentElement.setAttribute('data-theme', theme);

    function applyHref() {
        var t = window.oodThemeBoot ? window.oodThemeBoot.theme : theme;
        var path = '/ood/appearance/' + t + '/theme.css';
        // ★ 2026-11-10（P-03 令牌链）：theme-style 若指向 theme-vars.css（设计令牌），必须保持不动；
        //   只有本来就是 appearance 覆盖层的链接才随主题切换。口径与 ood.js 的 ood._applyThemeHref 一致。
        var a = document.getElementById('theme-style');
        if (a && (a.getAttribute('href') || '').indexOf('/ood/appearance/') !== -1
            && a.getAttribute('href') !== path) a.setAttribute('href', path);
        var b = document.getElementById('appearance-style');
        if (b && b.getAttribute('href') !== path) b.setAttribute('href', path);
    }
    applyHref();
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', applyHref);
    }

    /**
     * 运行时切换（供 RadThemeToggle / 设置页复用）。写 localStorage + 更新 data-theme 与两处 CSS 链接，
     * 并尽力同步 ood 全局域主题。
     */
    window.oodThemeBoot = {
        key: KEY,
        theme: theme,
        defaultTheme: DOMAIN_DEFAULT,
        apply: function (next) {
            if (!next) next = DOMAIN_DEFAULT;
            try { localStorage.setItem(KEY, next); } catch (e) { }
            document.documentElement.setAttribute('data-theme', next);
            window.oodThemeBoot.theme = next;
            applyHref();
            if (window.ood && typeof ood.setGlobalTheme === 'function') {
                try { ood.setGlobalTheme(next); } catch (e) { }
            }
            return next;
        }
    };
})();
