package com.profans.elmospace

import org.json.JSONObject

object WebInjectionScripts {
    private const val MESSAGE_REPLY_POPUPS =
        ".van-popup:is(.all-replies-popup, .comment-compose-popup, :has(> .emoji_types, > .show_message))"
    private const val LEGACY_MESSAGE_REPLY_POPUPS = ", .van-popup:has(> .commen_m_box, > .reply_con)"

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
            const root = document.documentElement;
            if ('$mode') {
                if (root.dataset.elmoHeader !== '$mode') root.dataset.elmoHeader = '$mode';
            } else if (root.dataset.elmoHeader) delete root.dataset.elmoHeader;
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

    internal fun watchThreadReadiness(probe: String, ticket: Int, listener: String): String =
        """
        (function() {
            const channel = window[${JSONObject.quote(listener)}];
            const root = document.documentElement;
            const probeBody = () => $probe
            const existing = window.__elmoThreadReadiness;
            if (existing && existing.ticket !== $ticket) existing.stop();
            if (probeBody() === 'thread-ready') {
                if (existing) existing.stop();
                return 'thread-ready';
            }
            if (!root || !channel || typeof channel.postMessage !== 'function') return null;
            if (existing && existing.ticket === $ticket) return 'thread-watching';
            const route = location.href;
            let frame = 0;
            const observer = new MutationObserver(() => {
                if (frame) return;
                frame = requestAnimationFrame(() => {
                    frame = 0;
                    if (route !== location.href) {
                        stop();
                    } else if (probeBody() === 'thread-ready') {
                        stop();
                        channel.postMessage('$ticket');
                    }
                });
            });
            const timeout = setTimeout(stop, 5500);
            function stop() {
                clearTimeout(timeout);
                if (frame) cancelAnimationFrame(frame);
                observer.disconnect();
                if (window.__elmoThreadReadiness?.ticket === $ticket) delete window.__elmoThreadReadiness;
            }
            window.__elmoThreadReadiness = { ticket: $ticket, stop };
            observer.observe(root, { childList: true, characterData: true, subtree: true });
            return 'thread-watching';
        })();
        """.trimIndent()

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
    fun imagePreviewObserver(
        bridgeName: String, observeMessageReply: Boolean, includeLegacyReplyPopups: Boolean,
        disableMaskLabel: String, restoreMaskLabel: String
    ): String {
        val bridgeNameLiteral = JSONObject.quote(bridgeName)
        val replyPopups = MESSAGE_REPLY_POPUPS + if (includeLegacyReplyPopups) LEGACY_MESSAGE_REPLY_POPUPS else ""
        return """
        (function() {
            const bridge = window[$bridgeNameLiteral];
            if (!document.documentElement || !bridge) return false;
            if (window.__androidPreviewSchedule) {
                window.__androidPreviewSchedule();
                return true;
            }
            window.__androidPreviewState = null;
            let replyVisible = null;
            ${previewEyeMask(disableMaskLabel, restoreMaskLabel)}
            const notify = function() {
                const modal = document.querySelector('.vel-modal');
                const visible = !!modal && getComputedStyle(modal).display !== 'none';
                if (window.__androidPreviewState !== visible) {
                    window.__androidPreviewState = visible;
                    bridge.setImagePreviewVisible(visible, location.href);
                }
                syncEyeMask(visible ? modal : null);
                if ($observeMessageReply) {
                    const root = location.pathname === '/m' || location.pathname === '/m/';
                    const replyPopups = ${JSONObject.quote(replyPopups)};
                    const anyVisible = root && Array.from(document.querySelectorAll(replyPopups)).some(
                        (popup) => popup.getClientRects().length > 0 && getComputedStyle(popup).visibility === 'visible'
                    );
                    if (replyVisible !== anyVisible) {
                        replyVisible = anyVisible;
                        bridge.setMessageReplyOverlayVisible(replyVisible);
                    }
                }
            };
            let frame = 0;
            const schedule = function() {
                if (!frame) frame = requestAnimationFrame(function() {
                    frame = 0;
                    notify();
                });
            };
            window.__androidPreviewSchedule = schedule;
            new MutationObserver(schedule).observe(document.documentElement, {
                childList: true,
                subtree: true,
                attributes: true,
                attributeFilter: ['class', 'style']
            });
            window.addEventListener('pagehide', resetEyeMask);
            window.addEventListener('pageshow', schedule);
            schedule();
            return true;
        })();
        """.trimIndent()
    }

    private fun previewEyeMask(disableLabel: String, restoreLabel: String): String = """
        const undimmedImages = new Set();
        let eyeModal = null, eyeImage = null, eyeButton = null, eyeResize = null, eyeSource = null;
        const eyeImageKey = image => image.getAttribute('src') || image.currentSrc;

        function resetEyeMask() {
            eyeImage?.removeAttribute('data-elmo-eye-mask-off');
            eyeModal?.removeAttribute('data-elmo-eye-mask');
            eyeModal?.removeEventListener('transitionend', schedule);
            if (eyeModal) window.removeEventListener('resize', schedule);
            eyeResize?.disconnect();
            eyeSource?.disconnect();
            eyeButton?.remove();
            eyeModal = eyeImage = eyeButton = eyeResize = eyeSource = null;
            undimmedImages.clear();
        }

        function syncEyeMask(modal) {
            const filter = document.documentElement.style.getPropertyValue('--elmo-post-image-filter');
            if (!modal || !filter || filter === 'none') {
                if (eyeModal) resetEyeMask();
                return;
            }
            if (eyeModal !== modal) {
                resetEyeMask();
                eyeModal = modal;
                window.addEventListener('resize', schedule);
                modal.addEventListener('transitionend', schedule);
                eyeSource = new MutationObserver(schedule);
                if (window.ResizeObserver) {
                    eyeResize = new ResizeObserver(schedule);
                    eyeResize.observe(modal);
                }
            }
            const photo = modal.querySelector('img.vel-img');
            if (eyeImage !== photo) {
                eyeSource.disconnect();
                if (eyeImage) {
                    eyeImage.removeAttribute('data-elmo-eye-mask-off');
                    eyeResize?.unobserve(eyeImage);
                }
                eyeImage = photo;
                if (photo) {
                    eyeResize?.observe(photo);
                    eyeSource.observe(photo, {attributes: true, attributeFilter: ['src', 'srcset']});
                }
            }
            const key = photo && eyeImageKey(photo);
            if (!key) {
                if (eyeButton) eyeButton.hidden = true;
                return;
            }
            if (!eyeButton) {
                eyeButton = document.createElement('button');
                eyeButton.className = 'elmo-eye-mask-toggle';
                eyeButton.type = 'button';
                eyeButton.addEventListener('click', function(event) {
                    event.stopPropagation();
                    const current = eyeModal?.querySelector('img.vel-img');
                    if (!current || current !== eyeImage) return;
                    const key = eyeImageKey(current);
                    if (!key) return;
                    if (!undimmedImages.delete(key)) undimmedImages.add(key);
                    syncEyeMask(eyeModal);
                });
                modal.setAttribute('data-elmo-eye-mask', '');
                modal.appendChild(eyeButton);
            }
            const disabled = undimmedImages.has(key);
            photo.toggleAttribute('data-elmo-eye-mask-off', disabled);
            const label = disabled ? ${JSONObject.quote(restoreLabel)} : ${JSONObject.quote(disableLabel)};
            if (eyeButton.textContent !== label) eyeButton.textContent = label;
            eyeButton.hidden = false;
            const outer = modal.getBoundingClientRect();
            const image = photo.getBoundingClientRect();
            const width = eyeButton.offsetWidth;
            const height = eyeButton.offsetHeight;
            const left = Math.round(Math.max(12, Math.min(outer.width - width - 12,
                (image.left + image.right - width) / 2 - outer.left)));
            const top = Math.round(Math.max(12, Math.min(outer.height - height - 12,
                image.top - outer.top - height - 8)));
            if (eyeButton.style.left !== left + 'px') eyeButton.style.left = left + 'px';
            if (eyeButton.style.top !== top + 'px') eyeButton.style.top = top + 'px';
        }
    """.trimIndent()

    fun messageListDedupe(enabled: Boolean): String =
        """
        (function() {
            const current = window.__elmoMessageListDedupe;
            if (!$enabled) {
                if (current) current.stop();
                return false;
            }
            if (current) { current.schedule(); return true; }
            if (!document.head || !document.documentElement) return false;

            const marker = 'data-elmo-duplicate-message';
            const stylesheet = document.createElement('style');
            stylesheet.textContent = '.message_item[' + marker + '] { display: none !important; }';
            document.head.appendChild(stylesheet);
            let hidden = new Set();
            let frame = 0;

            const textOf = (value) => String(value ?? '').replace(/\r\n?/g, '\n').trim();
            const avatarOf = (value) => {
                if (!value) return '';
                try {
                    const url = new URL(value, location.href);
                    if (!['https:', 'http:'].includes(url.protocol) ||
                        /(?:^|[\/._-])(?:default|placeholder|anonymous)(?:[\/._-]|$)/i.test(url.pathname)) return '';
                    return url.href;
                } catch (_) { return ''; }
            };
            const senderOf = (item) => {
                const id = String(item?.user_id ?? '');
                return /^[1-9][0-9]*$/.test(id) ? id : '';
            };
            const contentOf = (item) => {
                const raw = typeof item?.content === 'string' ? textOf(item.content) : '';
                if (!raw) return '';
                if (!/[<&]/.test(raw)) return JSON.stringify([raw, []]);
                const template = document.createElement('template');
                try { template.innerHTML = raw; } catch (_) { return raw; }
                const content = template.content;
                const media = Array.from(content.querySelectorAll('img, video, audio, iframe, source, object, embed, a[href]'))
                    .map((node) => [node.localName, node.getAttribute('src'), node.getAttribute('data'), node.getAttribute('href'),
                        node.getAttribute('srcset'), node.getAttribute('poster')]);
                return JSON.stringify([textOf(content.textContent), media]);
            };

            const scan = () => {
                frame = 0;
                const duplicates = new Set();
                if (location.pathname === '/m' || location.pathname === '/m/') {
                    for (const list of document.querySelectorAll('.content > .van-list')) {
                        const model = list.parentElement.__vue__?.list;
                        const rows = Array.from(list.querySelectorAll('.message_item'))
                            .filter((row) => row.closest('.van-list') === list);
                        const aligned = Array.isArray(model) && model.length === rows.length;
                        const groups = new Map();
                        rows.forEach((row, i) => {
                            const title = textOf(row.querySelector('.message > :first-child')?.textContent);
                            const time = textOf(row.querySelector(':scope > p')?.textContent);
                            const previewNode = row.querySelector('.message > .me_con');
                            const preview = textOf(previewNode?.textContent);
                            if (!title || !time || (previewNode && !preview)) return;
                            const img = row.querySelector(':scope > .van-image img');
                            const renderedAvatar = avatarOf(img?.getAttribute('src'));
                            const candidate = aligned ? model[i] : null;
                            const modelAvatar = avatarOf(candidate?.avatar_url);
                            const item = candidate && textOf(candidate.title) === title && textOf(candidate.log_time) === time &&
                                (!previewNode || textOf(candidate.content_preview) === preview) &&
                                (!renderedAvatar || !modelAvatar || renderedAvatar === modelAvatar) ? candidate : null;
                            if (!previewNode && !item) return;
                            const sender = senderOf(item);
                            const avatar = renderedAvatar || (item && modelAvatar) || '';
                            if (!sender && !avatar) return;

                            const key = JSON.stringify([title, time, preview]);
                            const peers = groups.get(key) || [];
                            const target = !previewNode && item
                                ? JSON.stringify([item.topic_id ?? '', item.comment_id ?? '']) : '';
                            const signature = peers.length ? contentOf(item) : null;
                            const match = peers.find((peer) => {
                                if (sender && peer.sender ? sender !== peer.sender : !avatar || avatar !== peer.avatar) return false;
                                if (target && peer.target && target !== peer.target) return false;
                                peer.signature ??= contentOf(peer.item);
                                return !signature || !peer.signature || signature === peer.signature;
                            });
                            if (match) {
                                duplicates.add(row);
                                match.sender ||= sender;
                                match.avatar ||= avatar;
                                match.signature ||= signature;
                            } else {
                                peers.push({ sender, avatar, target, signature, item });
                                groups.set(key, peers);
                            }
                        });
                    }
                }
                for (const row of hidden) if (!duplicates.has(row)) row.removeAttribute(marker);
                for (const row of duplicates) if (!hidden.has(row)) row.setAttribute(marker, '');
                hidden = duplicates;
            };
            const schedule = () => { if (!frame) frame = requestAnimationFrame(scan); };
            const observer = new MutationObserver(schedule);
            observer.observe(document.documentElement, { childList: true, subtree: true, characterData: true,
                attributes: true, attributeFilter: ['src'] });
            window.__elmoMessageListDedupe = {
                schedule,
                stop() {
                    observer.disconnect();
                    if (frame) cancelAnimationFrame(frame);
                    for (const row of hidden) row.removeAttribute(marker);
                    stylesheet.remove();
                    delete window.__elmoMessageListDedupe;
                }
            };
            schedule();
            return true;
        })();
        """.trimIndent()

    fun nativeSettingsShortcut(bridgeName: String): String {
        val bridgeNameLiteral = JSONObject.quote(bridgeName)
        return """
        (function() {
            if (!document.head || !document.body) return false;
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

            $mineGameCardRepair
            const refreshMineHeader = function() {
                if (ensureHistoryShortcut()) bindMineGameCard();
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

                const observer = new MutationObserver(refreshMineHeader);
                const observerTarget = document.body || document.documentElement;
                if (observerTarget) {
                    observer.observe(observerTarget, { childList: true, subtree: true });
                    window.__androidHeaderShortcutsV2Observer = observer;
                }
                window.__androidHeaderShortcutsV2Installed = true;
            }

            refreshMineHeader();
            return true;
        })();
        """.trimIndent()
    }

    private val mineGameCardRepair = """
        const mineCards = window.__elmoMineGameCards || (window.__elmoMineGameCards = new WeakMap());
        const cardState = window.__elmoMineGameCardState || (window.__elmoMineGameCardState = {owner: '', shown: false});
        function bindMineGameCard() {
            if (location.pathname !== '/m' && location.pathname !== '/m/') return;
            const panel = document.querySelector('.home_main > .main_box > .content > .top > .mine_box')?.closest('.content');
            const mine = panel?.__vue__;
            if (!mine || typeof mine.toData !== 'function' || typeof mine.${'$'}watch !== 'function' ||
                typeof mine.${'$'}set !== 'function' || !mine.userInfo || !mine.gameInfo) return;
            const existing = mineCards.get(mine);
            if (existing) { existing(); return; }

            function reconcile() {
                if (!panel.isConnected || (location.pathname !== '/m' && location.pathname !== '/m/')) return;
                const profile = mine.userInfo;
                const game = mine.gameInfo;
                const uid = String(profile?.uid ?? '');
                if (!/^[1-9][0-9]*${'$'}/.test(uid)) return;
                if (cardState.owner !== uid) { cardState.owner = uid; cardState.shown = false; }
                if (profile.show_game !== undefined) {
                    cardState.shown = profile.show_game === true || profile.show_game === 1 || profile.show_game === '1';
                    return;
                }
                if (cardState.shown && (game?.user_info || game?.base_info)) {
                    mine.${'$'}set(profile, 'show_game', true);
                }
            }
            mineCards.set(mine, reconcile);
            mine.${'$'}watch(() => [mine.userInfo, mine.userInfo?.show_game, mine.gameInfo], reconcile, {immediate: true});
        }
    """.trimIndent()

    fun hideWebNavCss(
        bottomClearancePx: Int = 0, opaqueHomeHeader: Boolean = false,
        alignTabletFeedTabs: Boolean = false, nativeHeaderCssPx: Float = 0f
    ): String =
        """
        (function() {
            if (!document.head) return false;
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
            const css = '.home_main > nav.bottom-nav, .home_main > .nav { display: none !important; }' +
                '.home_main:has(> nav.bottom-nav) > .main_box { margin-bottom: 0 !important; }' +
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
            if (style.textContent !== css) style.textContent = css;
            return true;
        })();
        """.trimIndent()

    // 活动中心等网页操作只更新 Vue 的 nav_now，不产生 URL 回调。
    fun watchCommunityWrites(enabled: Boolean) = """
        (() => {
            if (location.origin !== '${WebConstants.SITE_ORIGIN}') return;
            window.__elmoPlanActive = $enabled;
            if (!$enabled || window.__elmoPlanInstalled) return;
            window.__elmoPlanInstalled = true;
            const open = XMLHttpRequest.prototype.open;
            const pending = new WeakMap();
            function observe(method, url) {
                pending.delete(this);
                if (!window.__elmoPlanActive || String(method).toUpperCase() !== 'POST') return;
                const target = new URL(url, location.href);
                const topic = target.pathname === '/community/topic/publish';
                if (target.origin !== '${WebConstants.API_ORIGIN}' ||
                    (!topic && target.pathname !== '/community/comment/reply') ||
                    (topic && !/^\/m\/release\/?$/.test(location.pathname))) return;
                const marker = {};
                pending.set(this, marker);
                this.addEventListener('load', function() {
                    if (pending.get(this) !== marker || !window.__elmoPlanActive || this.status !== 200 ||
                        this.responseURL !== target.href) return;
                    try {
                        const body = this.responseType === 'json' ? this.response : JSON.parse(this.responseText);
                        if (String(body.Code) === '0') window['${WebConstants.JS_BRIDGE_NAME}']?.communityWriteSucceeded(topic);
                    } catch (_) {}
                }, {once:true});
            }
            XMLHttpRequest.prototype.open = function(method, url, ...rest) {
                const result = open.call(this, method, url, ...rest);
                try { observe.call(this, method, url); } catch (_) {}
                return result;
            };
        })();
    """.trimIndent()

    fun observeRootNav() = """
        (function() {
            window.__elmoStopRootNav?.();
            let observer, frame, timer, retries = 20;
            window.__elmoStopRootNav = () => {
                observer?.disconnect();
                cancelAnimationFrame(frame);
                clearTimeout(timer);
                delete window.__elmoStopRootNav;
            };
            function notify() {
                cancelAnimationFrame(frame);
                frame = requestAnimationFrame(() => window['${WebConstants.JS_BRIDGE_NAME}']?.rootNavChanged?.());
            }
            function bind() {
                if (!/^\/m\/?$/.test(location.pathname)) return;
                const root = document.querySelector('.home_main');
                const nav = root?.querySelector(':scope > nav.bottom-nav, :scope > .nav, :scope > .pc_nav');
                if (!nav) {
                    if (retries-- > 0) timer = setTimeout(bind, 100);
                    return;
                }
                observer?.disconnect();
                observer = new MutationObserver(() => {
                    if (!nav.isConnected) bind();
                    else notify();
                });
                observer.observe(root, {childList:true});
                observer.observe(nav, {subtree:true, attributes:true, attributeFilter:['aria-current','class']});
                notify();
            }
            bind();
        })();
    """.trimIndent()

    fun activeRootNavId() = """
        (function() {
            const root = document.querySelector('.home_main');
            if (!root || !/^\/m\/?$/.test(location.pathname)) return 0;
            const buttons = root.querySelectorAll(':scope > nav.bottom-nav > button');
            if (buttons.length === 5) return Array.from(buttons).findIndex(b => b.getAttribute('aria-current') === 'page') + 1;
            return Number(root.__vue__?.nav_now?.id) || 0;
        })();
    """.trimIndent()

    fun removeHideWebNavCss(): String =
        "(function(){window.__elmoStopRootNav?.();document.getElementById('android-hide-web-nav-style')?.remove();})();"

    fun searchCancelBack(): String =
        """
        (function() {
            if (window.__elmoSearchCancelBack) return;
            window.__elmoSearchCancelBack = true;
            // Bubble after the official onCancel has cleared its cached search state.
            document.addEventListener('click', function(event) {
                if (!/^\/m\/search\/?$/.test(location.pathname)) return;
                const cancel = event.target.closest('.searc_box > span');
                if (!cancel || cancel.textContent.trim() !== '取消') return;
                const back = cancel.closest('.content')?.querySelector(':scope > .head .return');
                if (!back) return;
                cancel.parentElement.querySelector('input')?.blur();
                back.click();
            });
        })();
        """.trimIndent()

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

    fun homeSortMenu(accent: String): String =
        """
        (function() {
            document.documentElement.style.setProperty('--elmo-sort-accent', ${JSONObject.quote(accent)});
            if (window.__elmoHomeSort) return;
            window.__elmoHomeSort = true;
            const style = document.createElement('style');
            style.textContent = `
                .van-popup[data-elmo-sort] {
                    position: fixed !important;
                    inset: var(--sort-y) auto auto var(--sort-x) !important;
                    width: min(152px, 90vw) !important;
                    height: auto !important;
                    max-height: var(--sort-space) !important;
                    overflow-y: auto !important;
                    border-radius: 14px !important;
                    box-shadow: 0 4px 18px rgba(0,0,0,.28) !important;
                    transform: none !important;
                    transition: none !important;
                }
                .van-popup[data-elmo-sort] > button {
                    height: 44px !important;
                    line-height: 44px !important;
                    font-size: 15px !important;
                    padding: 0 !important;
                    margin: 0 !important;
                }
                .van-popup[data-elmo-sort] > button[aria-current="true"] .van-action-sheet__name {
                    color: var(--elmo-sort-accent) !important;
                    -webkit-text-fill-color: currentColor !important;
                    font-weight: 600;
                }
                .van-popup[data-elmo-sort] > .van-action-sheet__cancel {
                    border-top: 1px solid rgba(128,128,128,.25) !important;
                }
                .van-popup[data-elmo-sort] > .van-action-sheet__cancel::before { display: none !important; }
            `;
            document.head.appendChild(style);

            function place(anchor, menu) {
                if (!anchor.getClientRects().length || !menu.getClientRects().length) return;
                const rect = anchor.getBoundingClientRect();
                const gap = 8;
                const above = rect.top - 2 * gap;
                const below = innerHeight - rect.bottom - 112 - gap;
                const up = below < menu.scrollHeight && above > below;
                const space = Math.max(44, up ? above : below);
                const x = Math.max(gap, Math.min(innerWidth - gap, rect.right) - menu.offsetWidth);
                const y = up ? rect.top - gap - Math.min(space, menu.scrollHeight) : rect.bottom + gap;
                menu.style.setProperty('--sort-space', space + 'px');
                menu.style.setProperty('--sort-x', x + 'px');
                menu.style.setProperty('--sort-y', y + 'px');
            }
            window.addEventListener('resize', function() {
                const menu = document.querySelector('.van-popup[data-elmo-sort]');
                const anchor = document.querySelector('.conditions1 .conditons_right');
                if (anchor && menu) place(anchor, menu);
            });
            // Let Vue open its own action sheet; keep its overlay, actions and pagination intact.
            document.addEventListener('click', function(event) {
                const trigger = event.target.closest('.conditions1 .conditons_right');
                if (!trigger || !/^\/m\/?$/.test(location.pathname)) return;
                requestAnimationFrame(function() {
                    if (!trigger.isConnected) return;
                    const current = trigger.textContent.trim();
                    for (const popup of document.querySelectorAll('.van-popup--bottom')) {
                        if (!popup.getClientRects().length) continue;
                        const items = popup.querySelectorAll(':scope > button.van-action-sheet__item');
                        if (!Array.from(items).some(item => item.textContent.trim() === current)) continue;
                        popup.setAttribute('data-elmo-sort', '');
                        items.forEach(item => item.setAttribute('aria-current', String(item.textContent.trim() === current)));
                        place(trigger, popup);
                        break;
                    }
                });
            }, true);
        })();
        """.trimIndent()

    fun homeSliderFix(): String =
        """
        (function() {
            const isHome = () => location.pathname === '/m' || location.pathname === '/m/';
            if (!isHome()) return false;
            if (window.__elmoRefreshHomeSlider) return window.__elmoRefreshHomeSlider();

            const install = (container) => {
                const listeners = new AbortController();
                const touchOptions = { capture: true, passive: true, signal: listeners.signal };
                let frame = 0;
                let gesture = null;
                let wrapSlide = null;
                let suppressTapUntil = 0;

                const track = () => container.querySelector(':scope > .swiper-wrapper');
                const slides = (wrapper) => wrapper
                    ? Array.from(wrapper.children).filter((slide) => slide.classList.contains('swiper-slide')) : [];
                const isDuplicate = (slide) => slide.classList.contains('swiper-slide-duplicate');
                const translateX = (wrapper) => {
                    const transform = wrapper.style.transform || wrapper.style.webkitTransform;
                    return transform && transform !== 'none' ? new DOMMatrixReadOnly(transform).m41 : 0;
                };
                const nearestSlide = (items, distance) => items.reduce((closest, slide) =>
                    !closest || distance(slide) < distance(closest) ? slide : closest, null);

                const sync = () => {
                    frame = 0;
                    if (!isHome() || !container.isConnected || !container.clientWidth || gesture) return;
                    const wrapper = track();
                    const items = slides(wrapper);
                    const originals = items.filter((slide) => !isDuplicate(slide));
                    const dots = container.querySelectorAll('.swiper-pagination .swiper-pagination-bullet');
                    if (!items.length) return;

                    // Read the transform target: Swiper can leave its index or active class stale.
                    const targetSlide = () => {
                        const target = items[0].offsetLeft - translateX(wrapper);
                        return nearestSlide(items, (slide) => Math.abs(slide.offsetLeft - target));
                    };
                    if (wrapSlide) {
                        const last = wrapSlide;
                        wrapSlide = null;
                        const swiper = container.swiper;
                        if (originals.length > 1 && last === originals[originals.length - 1] &&
                            targetSlide() === last && swiper && swiper.params && !swiper.params.loop &&
                            typeof swiper.slideTo === 'function') {
                            const position = translateX(wrapper);
                            if (position !== swiper.translate && typeof swiper.setWrapperTranslate === 'function') {
                                swiper.setWrapperTranslate(position);
                            }
                            swiper.slideTo(0, swiper.params.speed, true, true);
                        }
                    }

                    if (dots.length !== originals.length) return;
                    const active = targetSlide();
                    const index = isDuplicate(active)
                        ? Number(active.getAttribute('data-swiper-slide-index')) : originals.indexOf(active);
                    if (index < 0 || index >= dots.length || !Number.isInteger(index)) return;
                    dots.forEach((dot, i) => dot.classList.toggle('swiper-pagination-bullet-active', i === index));
                };
                const schedule = () => { if (!frame) frame = requestAnimationFrame(sync); };

                container.addEventListener('touchstart', (event) => {
                    suppressTapUntil = 0;
                    gesture = null;
                    if (event.touches.length !== 1 || !event.target.closest('.swiper-wrapper > .swiper-slide')) return;
                    const touch = event.touches[0];
                    const bounds = container.getBoundingClientRect();
                    const center = bounds.left + bounds.width / 2;
                    const visibleSlide = nearestSlide(slides(track()), (slide) => {
                        const box = slide.getBoundingClientRect();
                        return Math.abs(box.left + box.width / 2 - center);
                    });
                    gesture = { id: touch.identifier, x: touch.clientX, y: touch.clientY, slide: visibleSlide };
                }, touchOptions);
                container.addEventListener('touchend', (event) => {
                    const start = gesture;
                    gesture = null;
                    if (start && !event.touches.length) {
                        const touch = Array.from(event.changedTouches).find((item) => item.identifier === start.id);
                        const original = slides(track()).filter((slide) => !isDuplicate(slide));
                        const swiper = container.swiper;
                        if (touch && original.length > 1 && start.slide === original[original.length - 1] &&
                            swiper && swiper.params && !swiper.params.loop) {
                            const dx = start.x - touch.clientX;
                            const dy = Math.abs(start.y - touch.clientY);
                            const threshold = Math.max(28, Math.min(64, container.clientWidth * 0.12));
                            if (dx >= threshold && dx > dy * 1.25) {
                                wrapSlide = start.slide;
                                suppressTapUntil = performance.now() + 350;
                            }
                        }
                    }
                    schedule();
                }, touchOptions);
                container.addEventListener('touchcancel', () => { gesture = null; schedule(); }, touchOptions);
                container.addEventListener('click', (event) => {
                    if (event.detail && performance.now() < suppressTapUntil && event.target.closest('.swiper-slide')) {
                        event.preventDefault();
                        event.stopImmediatePropagation();
                    }
                    schedule();
                }, { capture: true, signal: listeners.signal });
                container.addEventListener('transitionend', schedule, { signal: listeners.signal });

                const observer = new MutationObserver(schedule);
                observer.observe(container, { childList: true, subtree: true, attributes: true,
                    attributeFilter: ['class', 'style'] });
                schedule();
                return () => {
                    listeners.abort();
                    observer.disconnect();
                    if (frame) cancelAnimationFrame(frame);
                };
            };

            let mounted = null;
            let dispose = null;
            const refresh = () => {
                if (isHome() && mounted && mounted.isConnected) return true;
                if (dispose) dispose();
                mounted = isHome() ? document.querySelector('.swiper-container1') : null;
                dispose = mounted ? install(mounted) : null;
                return !!mounted;
            };
            window.__elmoRefreshHomeSlider = refresh;
            new MutationObserver(refresh).observe(document.documentElement, { childList: true, subtree: true });
            return refresh();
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
            const root = document.querySelector('.home_main');
            const nav = root?.querySelector(':scope > nav.bottom-nav, :scope > .nav, :scope > .pc_nav');
            if (!nav) return false;
            const desktop = nav.classList.contains('pc_nav');
            const items = desktop ? nav.querySelectorAll(':scope > .pc_nav_item') :
                nav.matches('nav.bottom-nav') ? nav.querySelectorAll(':scope > button') : nav.children;
            const index = $webIndex - (desktop && items.length === 4 && $webIndex > 3 ? 2 : 1);
            const item = items[index];
            if (!item) return false;
            const active = button => button.matches('.ac, [aria-current="page"]');
            if (active(item)) return true;
            const home = items[0];
            if (active(home)) window.__elmoRetainedHomeScrollY = window.scrollY;
            const refreshAlreadyPending = sessionStorage.getItem('flus') !== null;
            item.click();
            // Older site builds set this flag on every tab click. Keep any flag already set by the site.
            if (!refreshAlreadyPending) sessionStorage.removeItem('flus');
            if ($webIndex === 1 && root.__vue__?.nav_now?.id === 1) {
                root.__vue__.${'$'}nextTick(() => requestAnimationFrame(() => {
                    if (active(home) && Number.isFinite(window.__elmoRetainedHomeScrollY)) {
                        window.scrollTo(0, window.__elmoRetainedHomeScrollY);
                    }
                }));
            }
            return true;
        })();
        """.trimIndent()

    fun navigateRetainingHome(publish: Boolean): String =
        """
        (function() {
            if (location.origin !== '${WebConstants.SITE_ORIGIN}' || !/^\/m(?:\/|$)/.test(location.pathname)) return false;
            const vm = document.querySelector('.home_main')?.__vue__;
            if ($publish) {
                const publish = document.querySelector('.home_main > nav.bottom-nav > button[aria-label="发布"]');
                if (!publish && typeof vm?.toPub !== 'function') return false;
                if (vm?.nav_now?.id === 1) window.__elmoRetainedHomeScrollY = window.scrollY;
                if (publish) publish.click();
                else vm.toPub();
            } else {
                const router = (vm || document.querySelector('.main')?.__vue__)?.${'$'}router;
                if (!router || typeof router.push !== 'function' || !router.resolve('/')?.route?.matched?.length) return false;
                router.push('/', () => {}, () => {});
            }
            return true;
        })();
        """.trimIndent()

    fun refreshRetainedHomeFeed(): String =
        """
        (function() {
            if (!['/m', '/m/'].includes(location.pathname)) return 'waiting';
            const root = document.querySelector('.home_main');
            if (root?.__vue__?.nav_now?.id !== 1) return 'waiting';
            const feed = root.querySelector(':scope > .main_box > #con.content');
            if (!feed || !feed.getClientRects().length) return 'waiting';
            const vm = feed.__vue__;
            if (!vm || typeof vm.scrollToTop !== 'function') return 'reload';
            if (vm.ajaxFlag || vm.loading1) return 'busy';
            delete window.__elmoRetainedHomeScrollY;
            if ('savedScrollTop' in vm) vm.savedScrollTop = 0;
            window.scrollTo(0, 0);
            vm.scrollToTop();
            return 'refreshed';
        })();
        """.trimIndent()

    fun refreshMessageCategory(): String =
        """
        (function() {
            if (location.pathname !== '/m' && location.pathname !== '/m/') return false;
            if (window.scrollY > 0) return false;
            for (const nav of document.querySelectorAll('.content > .nav')) {
                if (!nav.getClientRects().length || !nav.querySelector(':scope > .nav_item_c')) continue;
                const vm = nav.parentElement.__vue__;
                if (!vm || ![1, 2, 3, 4].includes(Number(vm.json?.type)) || !Array.isArray(vm.list) ||
                    typeof vm.scrollToTop !== 'function' || typeof vm.getUnreadNum !== 'function') continue;
                if (vm.ajaxFlag) return false;
                vm.scrollToTop();
                vm.getUnreadNum();
                return true;
            }
            return false;
        })();
        """.trimIndent()

    fun dismissMessageReplyPopup(): String =
        """
        (function() {
            const visible = (node) => node.getClientRects().length && getComputedStyle(node).visibility === 'visible';
            const zIndex = (node) => Number.parseInt(getComputedStyle(node).zIndex, 10) || 0;
            const popups = Array.from(document.querySelectorAll(${JSONObject.quote(MESSAGE_REPLY_POPUPS + LEGACY_MESSAGE_REPLY_POPUPS)})).filter(visible);
            const popup = popups.reduce((top, next) => !top || zIndex(next) >= zIndex(top) ? next : top, null);
            if (!popup) return 'none';
            const close = popup.querySelector('.van-popup__close-icon, .van-action-sheet__cancel');
            const overlay = Array.from(document.querySelectorAll('.van-overlay')).filter(visible)
                .find((node) => zIndex(node) === zIndex(popup) - 1);
            (close || overlay)?.click();
            return 'handled';
        })();
        """.trimIndent()

    fun clickMessageCategory(typeId: Int): String =
        """
        (function() {
            if (location.pathname !== '/m' && location.pathname !== '/m/') return false;
            const labels = ['\u56de\u590d', '\u83b7\u8d5e', '\u5173\u6ce8', '\u901a\u77e5'];
            for (const nav of document.querySelectorAll('.content > .nav')) {
                if (!nav.getClientRects().length) continue;
                const items = Array.from(nav.querySelectorAll(':scope > .nav_item'));
                if (items.length !== labels.length || !items.every((item, i) => item.textContent.trim() === labels[i])) continue;
                const target = items[$typeId - 1];
                if (!target) return false;
                if (!target.classList.contains('nav_item_c')) target.click();
                return true;
            }
            return false;
        })();
        """.trimIndent()
}
