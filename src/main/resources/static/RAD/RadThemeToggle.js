/**
 * RAD Theme Toggle - 6主题切换浮窗
 * Extracted from RAD.ftl inline scripts
 */
(function() {
    'use strict';

    // 主题配置
    var THEMES = [
        { id: 'dark',           icon: 'ri-moon-line',         label: '暗黑',   color: '#0d1117' },
        { id: 'light',          icon: 'ri-sun-line',          label: '亮色',   color: '#ffffff' },
        { id: 'high-contrast',  icon: 'ri-contrast-2-line',   label: '高对比', color: '#000000' },
        { id: 'blue',           icon: 'ri-water-flash-line',  label: '海洋蓝', color: '#001529' },
        { id: 'green',          icon: 'ri-leaf-line',         label: '清新绿', color: '#ebfbee' },
        { id: 'purple',         icon: 'ri-sparkling-line',    label: '优雅紫', color: '#f3f0ff' }
    ];

    /**
     * 设置主题
     */
    function setTheme(theme) {
        var themeStyle = document.getElementById('theme-style');
        if (themeStyle) {
            themeStyle.href = '/ood/appearance/' + theme + '/theme.css';
        }
        document.documentElement.setAttribute('data-theme', theme);
        localStorage.setItem('ood-theme', theme);

        // 同步 ood 框架主题
        if (typeof ood !== 'undefined' && typeof ood.setGlobalTheme === 'function') {
            ood.setGlobalTheme(theme);
        }

        // 更新按钮激活状态
        updateActiveButton(theme);
        // ★ 2026-09-01 切换后自动收起面板，避免遮挡聊天区域
        hidePanel();
    }

    /**
     * ★ 2026-09-01 主题面板：从右下角悬浮改为顶部工具栏触发（避免遮挡发送按钮）
     */
    function togglePanel() {
        var container = document.getElementById('rad-theme-toggle');
        if (!container) return;
        var showing = container.style.display === 'flex';
        container.style.display = showing ? 'none' : 'flex';
    }

    function hidePanel() {
        var container = document.getElementById('rad-theme-toggle');
        if (container) container.style.display = 'none';
    }

    /**
     * 更新按钮激活状态
     */
    function updateActiveButton(activeTheme) {
        var buttons = document.querySelectorAll('.rad-theme-btn');
        for (var i = 0; i < buttons.length; i++) {
            var btn = buttons[i];
            if (btn.getAttribute('data-theme') === activeTheme) {
                btn.classList.add('rad-theme-active');
            } else {
                btn.classList.remove('rad-theme-active');
            }
        }
    }

    /**
     * 注入样式：优先 ood 框架；无 ood 时回退原生 <style>
     * ★ 2026-09-11: 使本模块可脱离 ood 框架复用（chatnext 零 ood 依赖页面）
     */
    function injectStyle(css) {
        if (typeof ood !== 'undefined' && ood.CSS && typeof ood.CSS.addStyleSheet === 'function') {
            ood.CSS.addStyleSheet(css);
            return;
        }
        var id = 'rad-theme-toggle-style';
        var el = document.getElementById(id);
        if (!el) {
            el = document.createElement('style');
            el.id = id;
            document.head.appendChild(el);
        }
        el.appendChild(document.createTextNode(css));
    }

    /**
     * 添加主题切换浮窗
     */
    function addThemeToggle() {
        // 避免重复创建
        if (document.getElementById('rad-theme-toggle')) return;

        // 注入样式
        injectStyle(
            '#rad-theme-toggle {' +
            '    position: fixed;' +
            '    top: 44px;' +            // ★ 2026-09-01 modeBar(36px) 下方弹出，不再贴右下角遮挡发送按钮
            '    right: 10px;' +
            '    z-index: 1000;' +
            '    display: none;' +        // ★ 默认折叠，由主工具栏"切换主题"按钮触发
            '    flex-direction: column;' +
            '    gap: 6px;' +
            '    background: var(--ood-bg-secondary, #fff);' +
            '    border: 1px solid var(--ood-border, #ddd);' +
            '    border-radius: 8px;' +
            '    padding: 8px;' +
            '    box-shadow: 0 4px 16px rgba(0,0,0,0.18);' +
            '}' +
            '.rad-theme-btn {' +
            '    width: 36px;' +
            '    height: 36px;' +
            '    border-radius: 50%;' +
            '    border: 2px solid rgba(128, 128, 128, 0.3);' +
            '    background: var(--ood-bg-light);' +
            '    color: var(--ood-text);' +
            '    cursor: pointer;' +
            '    display: flex;' +
            '    align-items: center;' +
            '    justify-content: center;' +
            '    font-size: 16px;' +
            '    transition: all 0.2s ease;' +
            '    box-shadow: 0 2px 8px rgba(0,0,0,0.15);' +
            '}' +
            '.rad-theme-btn:hover {' +
            '    transform: scale(1.15);' +
            '    border-color: var(--ood-primary);' +
            '    box-shadow: 0 2px 12px rgba(0,0,0,0.25);' +
            '}' +
            '.rad-theme-active {' +
            '    border-color: var(--ood-primary);' +
            '    box-shadow: 0 0 0 2px var(--ood-primary);' +
            '}' +
            '.rad-theme-btn-label {' +
            '    position: absolute;' +
            '    right: 44px;' +
            '    background: var(--ood-bg-light);' +
            '    color: var(--ood-text);' +
            '    padding: 2px 8px;' +
            '    border-radius: 4px;' +
            '    font-size: 11px;' +
            '    white-space: nowrap;' +
            '    opacity: 0;' +
            '    pointer-events: none;' +
            '    transition: opacity 0.2s;' +
            '    box-shadow: 0 2px 6px rgba(0,0,0,0.15);' +
            '}' +
            '.rad-theme-btn:hover .rad-theme-btn-label {' +
            '    opacity: 1;' +
            '}'
        );

        // 创建容器
        var container = document.createElement('div');
        container.id = 'rad-theme-toggle';

        // 当前主题
        var currentTheme = localStorage.getItem('ood-theme') || 'dark';

        // 创建按钮
        for (var i = 0; i < THEMES.length; i++) {
            (function(themeConfig) {
                var btn = document.createElement('button');
                btn.className = 'rad-theme-btn';
                btn.setAttribute('data-theme', themeConfig.id);
                btn.setAttribute('title', themeConfig.label);
                btn.innerHTML = '<i class="' + themeConfig.icon + '"></i>' +
                    '<span class="rad-theme-btn-label">' + themeConfig.label + '</span>';

                if (themeConfig.id === currentTheme) {
                    btn.classList.add('rad-theme-active');
                }

                // 用色块指示器
                var indicator = document.createElement('span');
                indicator.style.cssText = 'position:absolute;bottom:2px;right:2px;width:8px;height:8px;border-radius:50%;background:' + themeConfig.color + ';border:1px solid rgba(128,128,128,0.3);';
                btn.style.position = 'relative';
                btn.appendChild(indicator);

                btn.addEventListener('click', function() {
                    setTheme(themeConfig.id);
                });

                container.appendChild(btn);
            })(THEMES[i]);
        }

        document.body.appendChild(container);

        // ★ 2026-09-01 点击页面其它区域自动收起主题面板
        document.addEventListener('click', function (e) {
            if (e.target.closest && e.target.closest('#rad-theme-toggle')) return;
            if (e.target.closest && e.target.closest('[data-rad-theme-trigger]')) return;
            hidePanel();
        });
    }

    // DOMContentLoaded 时自动创建
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', addThemeToggle);
    } else {
        addThemeToggle();
    }

    // 暴露给外部使用
    window.RAD = window.RAD || {};
    window.RAD.setTheme = setTheme;
    window.RAD.addThemeToggle = addThemeToggle;
    window.RAD.toggleThemePanel = togglePanel;   // ★ 2026-09-01 主工具栏触发
})();
