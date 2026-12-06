package com.profans.elmospace

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PfswFeedbackIntegrationTest {
    @Test fun lostUploadResponseRecoversReceiptWithoutSendingBodyTwice() {
        val expires = feedbackNow() + 604800
        val ticket = "pft_" + "a".repeat(32) + "." + "b".repeat(43)
        val receipt = """"id":"test-id","expires_at":$expires,"receipt_url":"https://fb.profans.cn/receipt/test-id#test-secret""""
        val draft = FeedbackUpload("""{"revision":1,"title":"测试"}""", "测试", emptyList(), null, 1)
        var uploads = 0
        val fake = PfswFeedback { request ->
            assertEquals(draft.draft, request.draft)
            when (request.path) {
                FEEDBACK_TICKET_PATH -> if (uploads == 0) {
                    assertNull(request.token)
                    val stream = java.io.ByteArrayOutputStream()
                    request.body!!.writeTo(stream)
                    val length = org.json.JSONObject(stream.toString("UTF-8")).getInt("content_length")
                    FeedbackResponse(201, """{"ticket":"$ticket","expires_at":$expires,"expires_in":600,"max_upload_bytes":$length}""")
                } else FeedbackResponse(200, """{"status":"completed",$receipt}""")
                FEEDBACK_UPLOAD_PATH -> {
                    assertEquals(ticket, request.token)
                    assertEquals(draft.payload.toByteArray().size, request.body!!.length)
                    uploads++
                    throw java.net.SocketTimeoutException()
                }
                else -> error("Unexpected fake route")
            }
        }
        assertTrue(runCatching { fake.submit(draft) }.exceptionOrNull() is java.net.SocketTimeoutException)
        assertEquals("test-id", fake.submit(draft).id)
        assertEquals(1, uploads)
    }

    @Test fun fakeReceiptSurvivesReloadAndFinalStatusDoesNotQueryAgain() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = FeedbackRecordStore(context)
        val id = "offline-${UUID.randomUUID()}"
        val now = feedbackNow()
        val expires = now + 604800
        var requests = 0
        val fake = PfswFeedback { request ->
            requests++
            when (request.path) {
                FEEDBACK_TICKET_PATH -> FeedbackResponse(200,
                    """{"status":"completed","id":"$id","expires_at":$expires,"receipt_url":"https://fb.profans.cn/receipt/$id#test-private"}""")
                "/receipts/$id" -> {
                    assertEquals("test-private", request.token)
                    FeedbackResponse(200, """{"id":"$id","channel":"elmospace","expires_at":$expires,
                        "status":"已处理","fix_version":"test","history":[{"time":1,"reply":"较旧"},
                        {"time":2,"reply":"最新"}]}""")
                }
                else -> error("Unexpected fake route")
            }
        }
        try {
            val receipt = fake.submit(FeedbackUpload("{}", "Local test only", emptyList(), null, 1))
            store.save(receipt)
            val updated = FeedbackWork.refresh(store, receipt, fake).record!!
            assertEquals("最新", updated.replies.first().reply)
            assertTrue(updated.completed)
            val reloaded = FeedbackRecordStore(context)
            assertEquals("test", FeedbackWork.refresh(reloaded, receipt, fake).record?.fixVersion)
            assertEquals(2, requests)
            assertNull(reloaded.get(id, expires))
            assertNull(reloaded.get(id))
        } finally {
            store.remove(id)
        }
    }
}
