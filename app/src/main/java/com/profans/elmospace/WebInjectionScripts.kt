package com.profans.elmospace

import org.json.JSONObject

object WebInjectionScripts {
    fun fixedCommunityHeader(mode: String): String =
        """
        (function() {
            if (!document.head) return;
            let style = document.getElementById('elmo-fixed-community-header');
            if (!style) {
                style = document.createElement('style');
                style.id = 'elmo-fixed-community-header';
                style.textContent = 'html[data-elmo-header=home] .home_main > :is(.head, .head_pc),' +
                    'html[data-elmo-header=thread] .content:has(> #scroll-area) > .head' +
                    '{visibility:hidden !important;pointer-events:none !important}';
                document.head.appendChild(style);
            }
            if ('$mode') document.documentElement.dataset.elmoHeader = '$mode';
            else delete document.documentElement.dataset.elmoHeader;
        })();
        """.trimIndent()

    internal fun communityLoadSignature(kind: CommunitySkeleton, path: String, topicId: String?): String {
        val selector = when (kind) {
            CommunitySkeleton.HOME ->
                ".home_main .index_con :is(.card_item, .card_item_1, .van-empty, .van-list__finished-text)"
            CommunitySkeleton.THREAD ->
                "#scroll-area > .card_item .card_m1 > :is(.card_tit, p), #scroll-area > .card_item .card_tit"
            CommunitySkeleton.GUIDES -> "#intro_scroll :is(.strage_item, .empty-state, .van-empty)"
            CommunitySkeleton.EXCHANGE -> ".content :is(.items .item .p_name, .van-empty)"
        }
        val expectedPath = org.json.JSONObject.quote(path)
        val expectedTopic = org.json.JSONObject.quote(topicId.orEmpty())
        val itemSelector = org.json.JSONObject.quote(selector)
        val threadChecks = if (kind == CommunitySkeleton.THREAD) """
                const root = item.closest('.content');
                const model = root && root.__vue__ && root.__vue__.obj;
                const loadedId = model && model.topic_id;
                if (loadedId && String(loadedId) !== $expectedTopic) return null;
                const article = block.querySelector('.card_m1');
                const body = article && article.querySelector(':scope > div:not(.card_tit)');
                if (!body || !body.getClientRects().length) return null;
                if (!loadedId && !body.textContent.trim() &&
                    !body.querySelector('img, video, iframe, .tp')) return null;
                if (body.dataset.elmoMediaPrepared !== $expectedTopic) {
                    prepareMedia(body);
                    body.dataset.elmoMediaPrepared = $expectedTopic;
                }
                return 'thread-ready';
        """.trimIndent() else """
                return [item.textContent.trim().length, Math.round(block.getBoundingClientRect().height)].join(':');
        """.trimIndent()
        val mediaPlaceholders = if (kind == CommunitySkeleton.THREAD) """
            function prepareMedia(body) {
                const viewport = document.getElementById('scroll-area');
                if (!viewport) return;
                const top = Math.max(0, viewport.getBoundingClientRect().top);
                const bottom = top + (viewport.clientHeight || window.innerHeight) * 1.5;
                const images = body.querySelectorAll('img');
                for (let i = 0; i < images.length && i < 24; i++) {
                    const img = images[i];
                    const box = img.getBoundingClientRect();
                    if (box.top >= bottom) break;
                    if (box.bottom < top || !img.getAttribute('src') || img.complete ||
                        img.closest('.emoji, [class*="emoticon"]')) continue;
                    const parent = img.parentElement;
                    const declaredWidth = parseFloat(img.getAttribute('width') || '0');
                    const standalone = parent && parent.children.length === 1 &&
                        !parent.textContent.trim() && /^(P|DIV|FIGURE)$/.test(parent.tagName);
                    if (box.height < 2 && (!standalone || (declaredWidth > 0 && declaredWidth < 48))) continue;
                    if (!document.getElementById('elmo-thread-media-placeholders')) {
                        const style = document.createElement('style');
                        style.id = 'elmo-thread-media-placeholders';
                        style.textContent = '#scroll-area img.elmo-media-pending{background:#8882;border-radius:6px}' +
                            '#scroll-area img.elmo-media-unmeasured{width:min(100%,26em);min-height:clamp(90px,26vw,174px)}';
                        document.head.appendChild(style);
                    }
                    const clear = function() {
                        img.classList.remove('elmo-media-pending', 'elmo-media-unmeasured');
                        img.removeEventListener('load', clear);
                        img.removeEventListener('error', clear);
                    };
                    img.classList.add('elmo-media-pending');
                    if (box.height < 2) img.classList.add('elmo-media-unmeasured');
                    img.addEventListener('load', clear);
                    img.addEventListener('error', clear);
                    if (img.complete) clear();
                }
            }
        """.trimIndent() else ""
        return """
            (function() {
                if (location.origin !== '${WebConstants.SITE_ORIGIN}' ||
                    location.pathname.replace(/\/$/, '') !== $expectedPath ||
                    ($expectedTopic && new URLSearchParams(location.search).get('id') !== $expectedTopic)) return null;
                $mediaPlaceholders
                const item = document.querySelector($itemSelector);
                if (!item || !item.textContent.trim() || !item.getClientRects().length) return null;
                const block = item.closest('.card_item, .strage_item, .item') || item;
                $threadChecks
            })();
            """.trimIndent()
    }

    fun threadFavoriteState(): String =
        """
        (function() {
            const root = document.querySelector('.content:has(> #scroll-area)');
            const model = root && root.__vue__ && root.__vue__.obj;
            if (model && typeof model.is_favor !== 'undefined') return !!Number(model.is_favor);
            return null;
        })();
        """.trimIndent()

    internal fun clickCommunityHeader(action: CommunityBrowserSurface.Action): String {
        val selector = when (action) {
            CommunityBrowserSurface.Action.SEARCH -> ".home_main > :is(.head, .head_pc) .search"
            CommunityBrowserSurface.Action.BACK -> ".content:has(> #scroll-area) > .head > img.return"
            CommunityBrowserSurface.Action.HOME -> ".content:has(> #scroll-area) > .head > img.home"
            CommunityBrowserSurface.Action.FAVORITE -> ".content:has(> #scroll-area) > .head > img.sc"
            CommunityBrowserSurface.Action.SHARE -> ".content:has(> #scroll-area) > .head > img.share"
        }
        val quoted = org.json.JSONObject.quote(selector)
        return """
            (function() {
                if (location.origin !== '${WebConstants.SITE_ORIGIN}') return false;
                const item = document.querySelector($quoted);
                if (!item) return false;
                item.click();
                return true;
            })();
            """.trimIndent()
    }
    fun imagePreviewObserver(bridgeName: String): String {
        val bridgeNameLiteral = JSONObject.quote(bridgeName)
        return """
        (function() {
            const bridge = window[$bridgeNameLiteral];
            if (!document.documentElement || !bridge) return false;
            if (window.__androidPreviewObserver) {
                window.__androidPreviewObserver.disconnect();
            }
            window.__androidPreviewState = null;
            const notify = function() {
                const modal = document.querySelector('.vel-modal');
                const visible = !!modal && getComputedStyle(modal).display !== 'none';
                if (window.__androidPreviewState !== visible) {
                    window.__androidPreviewState = visible;
                    bridge.setImagePreviewVisible(visible);
                }
            };
            window.__androidPreviewObserver = new MutationObserver(notify);
            window.__androidPreviewObserver.observe(document.documentElement, {
                childList: true,
                subtree: true,
                attributes: true,
                attributeFilter: ['class', 'style']
            });
            notify();
            return true;
        })();
        """.trimIndent()
    }

    fun nativeSettingsShortcut(bridgeName: String): String {
        val bridgeNameLiteral = JSONObject.quote(bridgeName)
        return """
        (function() {
            const androidBridgeName = $bridgeNameLiteral;
            const getAndroidBridge = function() {
                return window[androidBridgeName];
            };
            const styleId = 'android-history-shortcut-style';
            if (!document.getElementById(styleId)) {
                const style = document.createElement('style');
                style.id = styleId;
                style.textContent = `
                    .android-history-shortcut {
                        position: fixed;
                        right: .62rem;
                        top: .11rem;
                        width: .27rem;
                        height: .27rem;
                        padding: 0;
                        border: 0;
                        outline: 0;
                        background: transparent;
                        color: #fff;
                        display: flex;
                        align-items: center;
                        justify-content: center;
                        z-index: 103;
                        -webkit-tap-highlight-color: transparent;
                    }
                    @media (min-width: 551px) {
                        .android-history-shortcut {
                            right: calc((100vw - 550px) / 2 + .62rem);
                        }
                    }
                    .android-history-shortcut svg {
                        width: .25rem;
                        height: .25rem;
                        display: block;
                        pointer-events: none;
                    }
                `;
                document.head.appendChild(style);
            }

            const ensureHistoryShortcut = function() {
                const settings = document.querySelector(
                    '.home_main > .head > .set, .home_main > .head_pc > .set'
                );
                const current = document.querySelector('.android-history-shortcut');
                if (!settings) {
                    if (current) current.remove();
                    return false;
                }
                if (current) return true;

                const button = document.createElement('button');
                button.type = 'button';
                button.className = 'android-history-shortcut';
                button.setAttribute('aria-label', '历史记录');
                button.setAttribute('title', '历史记录');
                button.innerHTML =
                    '<svg viewBox="0 0 24 24" aria-hidden="true">' +
                    '<path d="M3.5 12a8.5 8.5 0 1 0 2.1-5.6" fill="none" ' +
                    'stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>' +
                    '<path d="M3.5 4.8v4.3h4.3M12 7.2v5.2l3.4 2" fill="none" ' +
                    'stroke="currentColor" stroke-width="1.8" stroke-linecap="round" ' +
                    'stroke-linejoin="round"/></svg>';
                document.body.appendChild(button);
                return true;
            };

            if (!window.__androidHeaderShortcutsV2Installed) {
                document.addEventListener('click', function(event) {
                    const bridge = getAndroidBridge();
                    if (!event.target || !event.target.closest || !bridge) return;
                    const historyTarget = event.target.closest('.android-history-shortcut');
                    const settingsTarget = event.target.closest(
                        '.home_main .head .set, .home_main .head_pc .set'
                    );
                    if (!historyTarget && !settingsTarget) return;
                    event.preventDefault();
                    event.stopPropagation();
                    event.stopImmediatePropagation();
                    if (historyTarget) {
                        bridge.openBrowsingHistory();
                    } else {
                        bridge.openNativeSettings();
                    }
                }, true);

                const observer = new MutationObserver(function() {
                    ensureHistoryShortcut();
                });
                const observerTarget = document.body || document.documentElement;
                if (observerTarget) {
                    observer.observe(observerTarget, { childList: true, subtree: true });
                    window.__androidHeaderShortcutsV2Observer = observer;
                }
                window.__androidHeaderShortcutsV2Installed = true;
            }

            ensureHistoryShortcut();
            return true;
        })();
        """.trimIndent()
    }

    fun hideWebNavCss(
        bottomClearancePx: Int = 0, opaqueHomeHeader: Boolean = false,
        alignTabletFeedTabs: Boolean = false, nativeHeaderCssPx: Float = 0f
    ): String =
        """
        (function() {
            const styleId = 'android-hide-web-nav-style';
            if (!window.__elmoCreativeShortcutMotion) {
                window.__elmoCreativeShortcutMotion = true;
                document.addEventListener('click', function(event) {
                    if (!['/m', '/m/'].includes(location.pathname)) return;
                    const item = event.target.closest && event.target.closest('.nav_con1 > div');
                    const label = item && item.querySelector('p, span');
                    const name = label && label.textContent.replace(/\s/g, '');
                    const bridge = window['${WebConstants.JS_BRIDGE_NAME}'];
                    if ((name === '创作征集' || name === '创作认证') && bridge) {
                        bridge.markHomeCreativeShortcut();
                    }
                }, true);
            }
            let style = document.getElementById(styleId);
            if (!style) {
                style = document.createElement('style');
                style.id = styleId;
                document.head.appendChild(style);
            }
            // 仅隐藏 home 根组件的五项底栏，不能影响消息页内部的 .content > .nav。
            style.textContent = '.home_main > .nav { display: none !important; }' +
                '.home_main :is(.head, .head_pc) img.set { filter: brightness(0) invert(1) !important; }' +
                ($opaqueHomeHeader
                    ? '.home_main > :is(.head, .head_pc) { background-color: #101214 !important; }'
                    : '') +
                ($bottomClearancePx > 0
                    ? '.home_main > .main_box { padding-bottom: ${bottomClearancePx}px !important; }'
                    : '') +
                ($alignTabletFeedTabs && $nativeHeaderCssPx > 0
                    ? 'html[data-elmo-header=home] .home_main #tab.index_tab.tab_box {' +
                        'width:min(100%,3.58rem) !important;max-width:100%;box-sizing:border-box}' +
                      'html[data-elmo-header=home] .home_main #tab.index_tab.tab_box_static {margin-inline:auto}' +
                      'html[data-elmo-header=home] .home_main #tab.index_tab.tab_box_fixed {' +
                        'top:${nativeHeaderCssPx}px !important;left:50%;transform:translateX(-50%)}'
                    : '') +
                '@media (prefers-reduced-motion: no-preference) {' +
                    '.van-popup:has(> .sign_box) { transition: opacity 210ms ease-out !important; }' +
                '}';
            return true;
        })();
        """.trimIndent()

    fun removeHideWebNavCss(): String =
        "(function(){var s=document.getElementById('android-hide-web-nav-style');if(s){s.remove();}})();"

    fun animatePageBack(): String =
        """
        (function() {
            window.__elmoAnimatedBackPath = location.pathname;
            if (window.__elmoReplayPageBack) return;
            let pending;
            let timer;
            window.__elmoReplayPageBack = function() {
                clearTimeout(timer);
                const button = pending;
                pending = null;
                if (button && button.isConnected && location.pathname === window.__elmoAnimatedBackPath) {
                    button.click();
                }
            };
            document.addEventListener('click', function(event) {
                if (!event.isTrusted || location.pathname !== window.__elmoAnimatedBackPath) return;
                const button = event.target.closest && event.target.closest('.head > img.return, .head_pc > img.return');
                const bridge = window['${WebConstants.JS_BRIDGE_NAME}'];
                if (!button || !bridge || typeof bridge.animatePageBack !== 'function') return;
                if (!pending) {
                    pending = button;
                    timer = setTimeout(window.__elmoReplayPageBack, 950);
                    try {
                        bridge.animatePageBack(location.href);
                    } catch (_) {
                        clearTimeout(timer);
                        pending = null;
                        return;
                    }
                }
                event.preventDefault();
                event.stopImmediatePropagation();
            }, true);
        })();
        """.trimIndent()

    fun feedImagePreloader(preloadEnabled: Boolean, preloadScreens: Int): String =
        """
        (function() {
            window.__androidFeedPreloadEnabled = $preloadEnabled;
            window.__androidFeedPreloadScreens = $preloadScreens;
            if (window.__androidFeedPreloaderInstalled) {
                window.__androidPreloadNextScreen && window.__androidPreloadNextScreen();
                return true;
            }

            const loaded = new Set();
            const activeLoads = [];
            let timer = 0;

            const preload = function() {
                if (!window.__androidFeedPreloadEnabled) return;
                if (location.pathname !== '/m' && location.pathname !== '/m/') return;
                const height = window.innerHeight || document.documentElement.clientHeight;
                if (!height) return;
                const screens = Math.max(1, Math.min(10, window.__androidFeedPreloadScreens || 1));

                Array.from(document.images).forEach(function(img) {
                    const rect = img.getBoundingClientRect();
                    if (rect.bottom < height || rect.top > height * (screens + 1)) return;

                    const source = [
                        img.currentSrc,
                        img.src,
                        img.getAttribute('data-src'),
                        img.getAttribute('data-original')
                    ].map(function(value) {
                        if (!value) return '';
                        try { return new URL(value, location.href).href; } catch (_) { return ''; }
                    }).find(function(value) {
                        return value.startsWith('http://') || value.startsWith('https://');
                    });
                    if (!source || loaded.has(source)) return;

                    loaded.add(source);
                    const request = new Image();
                    const srcset = img.getAttribute('srcset') || img.getAttribute('data-srcset');
                    if (srcset) request.srcset = srcset;
                    if (img.sizes) request.sizes = img.sizes;
                    request.onload = request.onerror = function() {
                        const index = activeLoads.indexOf(request);
                        if (index >= 0) activeLoads.splice(index, 1);
                    };
                    activeLoads.push(request);
                    request.src = source;
                });
            };

            const schedule = function() {
                clearTimeout(timer);
                timer = setTimeout(preload, 250);
            };

            window.__androidPreloadNextScreen = preload;
            window.__androidFeedPreloaderInstalled = true;
            document.addEventListener('scroll', schedule, true);
            window.addEventListener('resize', schedule);
            schedule();
            return true;
        })();
        """.trimIndent()

    fun homeSliderPaginationFix(): String =
        """
        (function() {
            if (location.pathname !== '/m' && location.pathname !== '/m/') return false;

            const install = function(container) {
                if (!container || container.__androidSliderPaginationFixed) return !!container;
                const pagination = container.querySelector('.swiper-pagination');
                if (!pagination) return false;

                const slides = function() {
                    return Array.from(container.querySelectorAll('.swiper-wrapper > .swiper-slide'))
                        .filter(function(slide) { return !slide.classList.contains('swiper-slide-duplicate'); });
                };
                const bullets = function() {
                    return Array.from(pagination.querySelectorAll('.swiper-pagination-bullet'));
                };
                const activeIndex = function(items) {
                    const active = container.querySelector('.swiper-slide-active');
                    if (active) {
                        const index = items.indexOf(active);
                        if (index >= 0) return index;
                    }
                    const swiper = container.swiper || container.__swiper__ || window.swiper;
                    if (swiper && typeof swiper.activeIndex === 'number') {
                        return Math.max(0, Math.min(items.length - 1, swiper.activeIndex));
                    }
                    return Math.max(0, bullets().findIndex(function(bullet) {
                        return bullet.classList.contains('swiper-pagination-bullet-active');
                    }));
                };
                const sync = function() {
                    const items = slides();
                    const dots = bullets();
                    if (!items.length || !dots.length) return;
                    const index = activeIndex(items);
                    dots.forEach(function(dot, dotIndex) {
                        dot.classList.toggle('swiper-pagination-bullet-active', dotIndex === index);
                    });
                };
                const schedule = function(delay) {
                    window.setTimeout(sync, delay || 0);
                    window.setTimeout(sync, 80);
                    window.setTimeout(sync, 260);
                };

                ['touchend', 'mouseup', 'transitionend', 'webkitTransitionEnd'].forEach(function(name) {
                    container.addEventListener(name, function() { schedule(0); }, true);
                });
                pagination.addEventListener('click', function() { schedule(0); }, true);

                const observer = new MutationObserver(function() { schedule(0); });
                observer.observe(container, {
                    childList: true,
                    subtree: true,
                    attributes: true,
                    attributeFilter: ['class', 'style']
                });

                container.__androidSliderPaginationFixed = true;
                container.__androidSliderPaginationObserver = observer;
                schedule(0);
                return true;
            };

            const tryInstall = function(attempt) {
                const container = document.querySelector('.swiper-container1');
                if (install(container)) return true;
                if (attempt < 12) window.setTimeout(function() { tryInstall(attempt + 1); }, 250);
                return false;
            };

            return tryInstall(0);
        })();
        """.trimIndent()

    fun tabletThreadSplitInterceptor(bridgeName: String): String {
        val bridgeNameLiteral = JSONObject.quote(bridgeName)
        return """
        (function() {
            if (location.pathname !== '/m' && location.pathname !== '/m/') return false;
            const bridge = window[$bridgeNameLiteral];
            if (!bridge || !bridge.openTabletThreadUrl) return false;
            if (window.__androidTabletRouterHook) return true;

            const hook = { timer: null, restore: null };
            window.__androidTabletRouterHook = hook;
            const install = function(attempt) {
                if (window.__androidTabletRouterHook !== hook) return;
                const roots = [document.getElementById('app'), document.querySelector('.main')]
                    .concat(Array.from(document.body ? document.body.children : []));
                const vm = roots.map(function(node) { return node && node.__vue__; })
                    .find(function(instance) { return instance && instance.${'$'}router; });
                const router = vm && vm.${'$'}router;
                if (!router || typeof router.resolve !== 'function') {
                    if (attempt < 20) hook.timer = setTimeout(function() { install(attempt + 1); }, 100);
                    else delete window.__androidTabletRouterHook;
                    return;
                }
                const wrap = function(original) {
                    return function(locationArg, onComplete, onAbort) {
                        const from = router.currentRoute;
                        let url;
                        if (from && from.name === 'home') {
                            try {
                                url = new URL(router.resolve(locationArg, from).href, location.href);
                            } catch (_) {}
                        }
                        if (url && url.origin === location.origin &&
                            /^\/m\/threadInfo\/?$/.test(url.pathname) &&
                            /^\d+$/.test(url.searchParams.get('id') || '')) {
                            bridge.openTabletThreadUrl(url.href);
                            if (typeof onComplete === 'function') onComplete(from);
                            return typeof onComplete === 'function' || typeof onAbort === 'function'
                                ? undefined : Promise.resolve(from);
                        }
                        return original.apply(this, arguments);
                    };
                };
                const push = router.push;
                const replace = router.replace;
                const pushHook = wrap(push);
                const replaceHook = wrap(replace);
                router.push = pushHook;
                router.replace = replaceHook;
                hook.restore = function() {
                    if (router.push === pushHook) router.push = push;
                    if (router.replace === replaceHook) router.replace = replace;
                };
            };
            install(0);
            return true;
        })();
        """.trimIndent()
    }

    fun removeTabletThreadSplitInterceptor(): String = """
        (function() {
            const hook = window.__androidTabletRouterHook;
            if (!hook) return false;
            delete window.__androidTabletRouterHook;
            clearTimeout(hook.timer);
            if (hook.restore) hook.restore();
            return true;
        })();
    """.trimIndent()

    fun clickWebNavItem(webIndex: Int): String =
        """
        (function() {
            // 消息页自身也有 .nav；必须精确选择 home 根组件的五项底栏。
            const nav = document.querySelector('.home_main > .nav');
            if (!nav) return false;
            const item = Array.from(nav.children)[$webIndex - 1];
            if (!item) return false;
            item.click();
            return true;
        })();
        """.trimIndent()
}
