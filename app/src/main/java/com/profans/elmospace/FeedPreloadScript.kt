package com.profans.elmospace

internal object FeedPreloadScript {
    const val PAUSE = "if(location.origin==='${WebConstants.SITE_ORIGIN}')window.__elmoFeedPreloader?.configure(0);"

    fun start(screensAhead: Int): String = """
        (function() {
            const onHome = () => location.origin === '${WebConstants.SITE_ORIGIN}' &&
                (location.pathname === '/m' || location.pathname === '/m/');
            if (!onHome() || !document.documentElement || !window.IntersectionObserver) return;
            if (window.__elmoFeedPreloader) return window.__elmoFeedPreloader.configure($screensAhead);

            const feedSelector = '.home_main .index_con';
            const mediaSelector = '.img_box img, [class*="image-grid"] img, [class*="img-grid"] img';
            const observed = new Set();
            const nearby = new Set();
            const recent = new Set();
            const inFlight = new Set();
            let feed = null, scroller = null, intersection = null;
            let screens = 0, timer = 0, lastScroll = -Infinity;
            const active = () => screens > 0 && !document.hidden && onHome();
            const viewportHeight = () => scroller?.clientHeight || window.innerHeight;

            function schedule() {
                if (!timer && active()) timer = setTimeout(pump, Math.max(0, 250 - (performance.now() - lastScroll)));
            }
            function imageSource(img) {
                for (const value of [img.getAttribute('data-src'), img.getAttribute('data-original'), img.currentSrc, img.getAttribute('src')]) {
                    if (!value) continue;
                    try {
                        const url = new URL(value, location.href);
                        if (url.protocol === 'https:') return url.href;
                    } catch (_) {}
                }
                return '';
            }
            function pump() {
                timer = 0;
                if (!active() || !feed?.isConnected || inFlight.size >= 2) return;
                if (performance.now() - lastScroll < 250) return schedule();
                const height = viewportHeight();
                const bottom = scroller ? Math.min(window.innerHeight, scroller.getBoundingClientRect().bottom) : height;
                const queue = [];
                for (const img of nearby) {
                    if (!img.isConnected || !feed.contains(img)) continue;
                    const rect = img.getBoundingClientRect();
                    if (!rect.width || !rect.height || rect.top < bottom || rect.top > bottom + height * screens) continue;
                    queue.push([rect.top, img]);
                }
                queue.sort((a, b) => a[0] - b[0]);
                for (const [, img] of queue) {
                    if (inFlight.size >= 2) break;
                    const source = imageSource(img);
                    const srcset = img.getAttribute('data-srcset') || img.getAttribute('srcset') || '';
                    const key = JSON.stringify([source, srcset, img.sizes]);
                    if (!source || recent.has(key) || (img.naturalWidth && img.currentSrc === source)) continue;
                    if (recent.size >= 256) recent.delete(recent.values().next().value);
                    recent.add(key);
                    const request = new Image();
                    inFlight.add(request);
                    request.onload = request.onerror = () => {
                        request.onload = request.onerror = null;
                        inFlight.delete(request);
                        schedule();
                    };
                    request.fetchPriority = 'low';
                    if (img.sizes) request.sizes = img.sizes;
                    if (srcset) request.srcset = srcset;
                    request.src = source;
                }
            }
            function track(img) {
                if (observed.has(img) || !img.matches(mediaSelector) || !img.closest('.card_item, .card_item_1')) return;
                observed.add(img);
                intersection.observe(img);
            }
            function untrack(img) {
                if (!observed.delete(img)) return;
                nearby.delete(img);
                intersection.unobserve(img);
            }
            function visitImages(node, action) {
                if (node.nodeType !== 1) return;
                if (node.tagName === 'IMG') action(node);
                else node.querySelectorAll('img').forEach(action);
            }
            function bind(next) {
                intersection?.disconnect();
                observed.clear();
                nearby.clear();
                feed = next;
                scroller = null;
                if (!feed) return;
                for (let node = feed; node && node !== document.body; node = node.parentElement) {
                    if (node.clientHeight > 0 && /^(auto|scroll|overlay)$/.test(getComputedStyle(node).overflowY)) {
                        scroller = node;
                        break;
                    }
                }
                const observer = new IntersectionObserver(entries => {
                    if (intersection !== observer || !active()) return;
                    for (const entry of entries) {
                        if (!observed.has(entry.target)) continue;
                        if (entry.isIntersecting) nearby.add(entry.target);
                        else nearby.delete(entry.target);
                    }
                    schedule();
                }, {root: scroller, rootMargin: '0px 0px ' + (screens * viewportHeight()) + 'px 0px'});
                intersection = observer;
                feed.querySelectorAll(mediaSelector).forEach(track);
            }
            const mutations = new MutationObserver(records => {
                if (!active()) return;
                if (!feed?.isConnected) {
                    const next = document.querySelector(feedSelector);
                    if (next !== feed) bind(next);
                    return;
                }
                for (const record of records) {
                    if (!feed.contains(record.target)) continue;
                    record.removedNodes.forEach(node => visitImages(node, img => {
                        if (!feed.contains(img)) untrack(img);
                    }));
                    record.addedNodes.forEach(node => visitImages(node, img => {
                        if (feed.contains(img)) track(img);
                    }));
                }
            });
            function onScroll() {
                if (!active()) return;
                lastScroll = performance.now();
                if (nearby.size) schedule();
            }
            function rebind() { bind(active() ? document.querySelector(feedSelector) : null); }
            function configure(value) {
                if (value === screens) return;
                clearTimeout(timer);
                timer = 0;
                if (screens === 0) {
                    mutations.observe(document.documentElement, {childList: true, subtree: true});
                    document.addEventListener('scroll', onScroll, {capture: true, passive: true});
                    window.addEventListener('resize', rebind);
                    document.addEventListener('visibilitychange', rebind);
                }
                screens = value;
                if (!screens) {
                    mutations.disconnect();
                    document.removeEventListener('scroll', onScroll, true);
                    window.removeEventListener('resize', rebind);
                    document.removeEventListener('visibilitychange', rebind);
                }
                lastScroll = performance.now();
                rebind();
            }
            window.__elmoFeedPreloader = {configure};
            configure($screensAhead);
        })();
    """.trimIndent()
}
