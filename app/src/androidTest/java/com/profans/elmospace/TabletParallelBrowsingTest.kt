package com.profans.elmospace

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class TabletParallelBrowsingTest {
    @Test
    fun splitNavigationAndRailFadeWorkInAllTabletMenuLayouts() {
        for (right in listOf(false, true)) for (floating in listOf(false, true)) {
            withTabletFixture(right, floating, 2) { activity, webView, controller ->
                val rail = activity.findViewById<BottomMenuView>(R.id.bottomNavigation)
                val frame = activity.findViewById<View>(R.id.contentFrame)
                val initialWidth = onMain { webView.width }
                val initialX = onMain { screenX(webView) }
                assertEquals(right, onMain { screenX(rail) > screenX(frame) })
                assertEquals(floating, onMain { rail.isFloating })

                evaluate(webView, "document.querySelector('#regular .card_m').click()")
                val detail = awaitDetail(controller, 12345)
                waitUntil { onMain { webView.width in 1 until initialWidth } }
                val splitWidth = onMain { webView.width }
                evaluate(webView, "document.querySelector('.vel-modal').style.display = 'block'")
                waitUntil { onMain { rail.visibility == View.INVISIBLE } }
                assertEquals(splitWidth, onMain { webView.width })
                evaluate(webView, "document.querySelector('.vel-modal').style.display = 'none'")
                waitUntil { onMain { rail.visibility == View.VISIBLE && rail.alpha == 1f } }
                assertEquals(splitWidth, onMain { webView.width })

                val retainedDuringInterrupt = onMain {
                    val animated = ValueAnimator.areAnimatorsEnabled()
                    controller.close()
                    assertTrue(controller.open(detailUrl(12346)))
                    animated
                }
                val reopened = awaitDetail(controller, 12346)
                if (retainedDuringInterrupt) assertSame(detail, reopened)
                onMain { activity.onBackPressedDispatcher.onBackPressed() }
                waitUntil { onMain { controller.detailWebView == null && webView.width == initialWidth } }
                assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, onMain { webView.layoutParams.width })
                assertEquals(initialX, onMain { screenX(webView) })

                evaluate(webView, "document.querySelector('#pinned').click()")
                awaitDetail(controller, 12346)
                onMain { activity.findViewById<View>(R.id.navFollow).performClick() }
                waitUntil { onMain { controller.detailWebView == null && webView.width == initialWidth } }
                waitUntil { evaluate(webView, "window.fixtureTab") == "2" }
                assertEquals("false", evaluate(webView, "!!window.__androidTabletRouterHook"))
            }
        }
    }

    @Test
    fun notificationReturnPreservesDraftAndDefersHomeRefreshWhileSplitIsOpen() {
        for (minutes in listOf(0, 2)) {
            withTabletFixture(right = true, floating = true, minutes = minutes) { activity, webView, controller ->
                val baseline = evaluate(webView, "window.fixtureRefreshes").toInt()
                evaluate(webView, "document.querySelector('#regular .card_m').click()")
                val detail = awaitDetail(controller, 12345)
                evaluate(detail, "document.querySelector('#draft').value = 'unsent reply'")
                onMain { activity.openForegroundNotification(CommunityMessageType.LIKE) }
                waitUntil { evaluate(webView, "window.fixtureTab === 4 && window.fixtureCategory === 2") == "true" }
                assertTrue(onMain { controller.hasSuspendedSplit })
                assertSame(detail, onMain { controller.detailWebView })

                evaluate(webView, "document.querySelector('.all-replies-popup').style.display = 'block'")
                val rail = activity.findViewById<BottomMenuView>(R.id.bottomNavigation)
                waitUntil { onMain { !rail.isVisibilityRequested } }
                onMain { activity.onBackPressedDispatcher.onBackPressed() }
                waitUntil { onMain { rail.isVisibilityRequested } }
                assertEquals("4", evaluate(webView, "window.fixtureTab"))

                onMain { activity.onBackPressedDispatcher.onBackPressed() }
                waitUntil { evaluate(webView, "window.fixtureTab") == "1" }
                waitUntil { onMain { controller.hasVisibleSplit } }
                assertSame(detail, onMain { controller.detailWebView })
                assertEquals("\"unsent reply\"", evaluate(detail, "document.querySelector('#draft').value"))
                assertEquals(baseline, evaluate(webView, "window.fixtureRefreshes").toInt())
                onMain { activity.onBackPressedDispatcher.onBackPressed() }
                waitUntil { onMain { controller.detailWebView == null } }
                if (minutes == 0) waitUntil { evaluate(webView, "window.fixtureRefreshes").toInt() == baseline + 1 }
                else assertEquals(baseline, evaluate(webView, "window.fixtureRefreshes").toInt())
            }
        }
    }

    private fun withTabletFixture(
        right: Boolean,
        floating: Boolean,
        minutes: Int,
        block: (MainActivity, WebView, TabletParallelBrowserController) -> Unit
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue(WindowLayout.isTabletLandscapeLayout(context))
        val restore = listOf<() -> Unit>(
            AppPreferences.isParallelBrowsingEnabled(context).let { { AppPreferences.setParallelBrowsingEnabled(context, it) } },
            AppPreferences.isTabletMenuOnRight(context).let { { AppPreferences.setTabletMenuOnRight(context, it) } },
            AppPreferences.isFloatingBottomMenuEnabled(context).let { { AppPreferences.setFloatingBottomMenuEnabled(context, it) } },
            AppPreferences.getHomeFeedRetentionMinutes(context).let { { AppPreferences.setHomeFeedRetentionMinutes(context, it) } },
            AppPreferences.isAutoSignInEnabled(context).let { { AppPreferences.setAutoSignInEnabled(context, it) } },
            AppPreferences.areCommunityNotificationsEnabled(context).let { { AppPreferences.setCommunityNotificationsEnabled(context, it) } },
            AppPreferences.isDeviceSecurityCheckEnabled(context).let { { AppPreferences.setDeviceSecurityCheckEnabled(context, it) } },
            AppPreferences.isStartupUpdateCheckEnabled(context).let { { AppPreferences.setStartupUpdateCheckEnabled(context, it) } }
        )
        val fixtureUrl = "https://gf2-bbs.exiliumgf.com/m/?tablet_fixture=1"
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        var opened: MainActivity? = null
        try {
            AppPreferences.setParallelBrowsingEnabled(context, true)
            AppPreferences.setTabletMenuOnRight(context, right)
            AppPreferences.setFloatingBottomMenuEnabled(context, floating)
            AppPreferences.setHomeFeedRetentionMinutes(context, minutes)
            AppPreferences.setAutoSignInEnabled(context, false)
            AppPreferences.setCommunityNotificationsEnabled(context, false)
            AppPreferences.setDeviceSecurityCheckEnabled(context, false)
            AppPreferences.setStartupUpdateCheckEnabled(context, false)
            val activity = (instrumentation.startActivitySync(intent) as MainActivity).also { opened = it }
            val webView = activity.findViewById<WebView>(R.id.webView)
            val controllerField = MainActivity::class.java.getDeclaredField("tabletParallelBrowser")
                .apply { isAccessible = true }
            val controller = controllerField.get(activity) as TabletParallelBrowserController
            val fixture = """
                <html><body>
                  <div id="app" class="home_main"><div class="main_box"><div id="con" class="content"><div class="index_con">
                  <div class="index_news">
                    <div id="pinned" class="index_news_item">
                      <a href="/m/threadInfo?id=12346">置顶公告</a>
                    </div>
                  </div>
                  <div id="regular" class="card_item">
                    <div class="card_m">普通贴文</div>
                    <a href="/m/threadInfo?id=12345">详情链接</a>
                  </div>
                  </div></div><div id="messages" class="content" style="display:none"><div class="nav">
                    <span class="nav_item nav_item_c">回复</span><span class="nav_item">获赞</span>
                    <span class="nav_item">关注</span><span class="nav_item">通知</span>
                  </div></div></div>
                  <div class="nav" id="tabs"><div class="ac">主页</div><div>关注</div><div>发布</div><div>消息</div><div>我的</div></div>
                  </div>
                  <div class="vel-modal" style="display:none"></div>
                  <div class="van-popup all-replies-popup" style="display:none">
                    <button class="van-popup__close-icon" onclick="this.parentNode.style.display = 'none'">Close</button>
                  </div>
                  <script>
                    const router = {
                      currentRoute: {name: 'home'},
                      resolve: href => ({href}),
                      push: () => Promise.resolve(),
                      replace: () => Promise.resolve()
                    };
                     window.fixtureTab = 1;
                     window.fixtureCategory = 1;
                     window.fixtureRefreshes = 0;
                     const vm = {${'$'}router: router, nav_now: {id:1}, ${'$'}nextTick: cb => Promise.resolve().then(cb)};
                     document.querySelector('#app').__vue__ = vm;
                     document.querySelector('#con').__vue__ = {scrollToTop: () => window.fixtureRefreshes++};
                     document.querySelectorAll('#tabs > div').forEach((item, index, tabs) => {
                       item.onclick = () => {
                         tabs.forEach(tab => tab.classList.toggle('ac', tab === item));
                         vm.nav_now.id = window.fixtureTab = index + 1;
                         document.querySelector('#con').style.display = index === 0 ? '' : 'none';
                         document.querySelector('#messages').style.display = index === 3 ? '' : 'none';
                       };
                     });
                     document.querySelectorAll('#messages .nav_item').forEach((item, index, tabs) => {
                       item.onclick = () => {
                         tabs.forEach(tab => tab.classList.toggle('nav_item_c', tab === item));
                         window.fixtureCategory = index + 1;
                       };
                     });
                    for (const item of document.querySelectorAll('#pinned, #regular')) {
                      item.addEventListener('click', event => {
                        event.preventDefault();
                        router.push(item.querySelector('a').getAttribute('href'));
                      });
                    }
                  </script>
                </body></html>
            """.trimIndent()
            onMain {
                activity.tabletDetailTestResponse = { request ->
                    val id = request.url.getQueryParameter("id")
                    if (request.isForMainFrame && request.url.path == "/m/threadInfo" && id in setOf("12345", "12346")) {
                        htmlResponse("""<html><body data-fixture-topic="$id"><div class="content"><div id="scroll-area">
                            <div class="card_item"><div class="card_m1"><div class="card_tit">Fixture $id</div>
                            <div><p>Fixture content</p><textarea id="draft"></textarea></div></div></div>
                            </div></div></body></html>""")
                    } else null
                }
                webView.stopLoading()
                val originalClient = webView.webViewClient
                webView.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        if (request.isForMainFrame && request.url.toString() == fixtureUrl) {
                            return htmlResponse(fixture)
                        }
                        return originalClient.shouldInterceptRequest(view, request)
                    }

                    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                        originalClient.onPageStarted(view, url, favicon)
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        originalClient.onPageFinished(view, url)
                    }

                    override fun onPageCommitVisible(view: WebView, url: String) {
                        originalClient.onPageCommitVisible(view, url)
                    }

                    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                        originalClient.doUpdateVisitedHistory(view, url, isReload)
                    }
                }
                webView.loadUrl(fixtureUrl)
            }
            waitUntil { evaluate(webView, "!!document.querySelector('#regular')") == "true" }
            val currentUrl = onMain { webView.url }
            assertTrue(
                "Fixture URL was $currentUrl; location=${evaluate(webView, "location.href")}",
                WebRouteRules.isRootUrl(currentUrl)
            )
            assumeTrue(onMain { controller.hasMeasuredSpace() })
            waitUntil { evaluate(webView, "!!window.__androidTabletRouterHook?.restore") == "true" }
            block(activity, webView, controller)
        } finally {
            onMain { opened?.finish(); restore.forEach { it() } }
            instrumentation.waitForIdleSync()
        }
    }

    private fun detailUrl(id: Int) = "https://gf2-bbs.exiliumgf.com/m/threadInfo?id=$id"

    private fun htmlResponse(html: String) =
        WebResourceResponse("text/html", "UTF-8", ByteArrayInputStream(html.toByteArray(Charsets.UTF_8)))

    private fun screenX(view: View) = IntArray(2).also(view::getLocationOnScreen)[0]

    private fun awaitDetail(controller: TabletParallelBrowserController, id: Int): WebView {
        waitUntil {
            val detail = onMain { controller.detailWebView } ?: return@waitUntil false
            evaluate(detail, "document.body?.dataset?.fixtureTopic") == "\"$id\""
        }
        return onMain { requireNotNull(controller.detailWebView) }
    }

    private fun evaluate(webView: WebView, script: String): String {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val latch = CountDownLatch(1)
        var result = ""
        instrumentation.runOnMainSync {
            webView.evaluateJavascript(script) {
                result = it
                latch.countDown()
            }
        }
        assertTrue("JavaScript callback timed out", latch.await(5, TimeUnit.SECONDS))
        return result
    }

    private fun <T> onMain(block: () -> T): T {
        var result: T? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = block() }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (System.nanoTime() < deadline) {
            if (condition()) return
            Thread.sleep(100)
        }
        assertTrue("Timed out waiting for tablet UI state", condition())
    }
}
