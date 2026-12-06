package com.profans.elmospace

import java.io.ByteArrayInputStream
import java.net.SocketTimeoutException
import org.junit.Assert.*
import org.junit.Test

class PfswFeedbackTest {
    @Test fun schemaRequestsAreAnonymousAndFailuresHaveDistinctMessages() {
        val api = PfswFeedback { request ->
            assertEquals(FEEDBACK_SCHEMA_PATH, request.path)
            assertNull(request.token)
            assertNull(request.body)
            FeedbackResponse(403, "")
        }
        val error = runCatching(api::schema).exceptionOrNull()!!
        assertTrue(feedbackSchemaError(error).contains("HTTP 403"))
        assertTrue(feedbackSchemaError(java.net.UnknownHostException()).contains("DNS"))
        assertTrue(feedbackSchemaError(SocketTimeoutException()).contains("超时"))
        assertTrue(feedbackSchemaError(javax.net.ssl.SSLHandshakeException("test")).contains("安全连接"))
        assertTrue(feedbackSchemaError(InvalidFeedbackSchema()).contains("不是有效的表单"))
    }

    @Test fun acceptsOnlyTheCanonicalPrivateReceipt() {
        assertEquals("private-token", parseFeedbackReceiptToken("https://fb.profans.cn/receipt/id#private-token", "id"))
        listOf("http://fb.profans.cn/receipt/id#secret", "https://fb.profans.cn.evil/receipt/id#secret",
            "https://x@fb.profans.cn/receipt/id#secret", "https://fb.profans.cn:443/receipt/id#secret",
            "https://fb.profans.cn/receipt/other#secret", "https://fb.profans.cn/receipt/id?key=secret#secret",
            "https://fb.profans.cn/receipt/id#private%2Dtoken").forEach {
            assertNull(parseFeedbackReceiptToken(it, "id"))
        }
    }

    @Test fun timeoutRateLimitServerErrorAndSchemaChangeKeepTheRequestObject() {
        val draft = FeedbackUpload("{}", "test", emptyList(), null, 1)
        val events = mutableListOf<FeedbackRequest>()
        var step = 0
        val api = PfswFeedback { request ->
            events += request
            when (step++) {
                0 -> throw SocketTimeoutException()
                1 -> FeedbackResponse(429, "not JSON", "120")
                2 -> FeedbackResponse(503, "")
                else -> FeedbackResponse(409, "")
            }
        }
        assertTrue(runCatching { api.submit(draft, 10) }.exceptionOrNull() is SocketTimeoutException)
        val rateLimit = runCatching { api.submit(draft, 10) }.exceptionOrNull() as FeedbackHttpError
        assertEquals(429, rateLimit.status)
        assertEquals(120L, rateLimit.retrySeconds)
        assertEquals(503, (runCatching { api.submit(draft, 10) }.exceptionOrNull() as FeedbackHttpError).status)
        assertEquals(409, (runCatching { api.submit(draft, 10) }.exceptionOrNull() as FeedbackHttpError).status)
        assertTrue(events.all { it.path == FEEDBACK_TICKET_PATH && it.token == null &&
            it.draft == draft.draft && it.phase == FeedbackPhase.TICKET })
        assertNotEquals(draft.key, FeedbackUpload("{}", "other", emptyList(), null, 1).key)
    }

    @Test fun rejectsRedirectAndNeverPutsReceiptTokenInRequestPath() {
        val record = FeedbackReceipt("sample-id", "abc-secret", "Test", 100, 400)
        val api = PfswFeedback { request ->
            assertEquals("/receipts/sample-id", request.path)
            assertEquals("abc-secret", request.token)
            FeedbackResponse(302, "")
        }
        assertEquals(302, (runCatching { api.receipt(record) }.exceptionOrNull() as FeedbackHttpError).status)
    }

    @Test fun doesNotQueryExpiredCoolingDownOrCompletedRecords() {
        val record = FeedbackReceipt("id", "token", "test", 0, 180, nextQuery = 120)
        assertFalse(record.canQuery(119))
        assertTrue(record.canQuery(120))
        assertFalse(record.canQuery(180))
        assertFalse(record.copy(status = "已处理").canQuery(120))
    }

    @Test fun capsDataAndUsesDocumentedPartNames() {
        assertTrue(runCatching { readFeedbackBytes(ByteArrayInputStream(ByteArray(5)), 4) }
            .exceptionOrNull() is InvalidFeedbackAttachment)
        val upload = FeedbackUpload("{}", "test", listOf(FeedbackImage("image/png", byteArrayOf(65), 1, 1)), "诊断", 1)
        val wire = multipartParts("boundary", "{}".toByteArray(), upload)
            .joinToString("") { it.toString(Charsets.UTF_8) }
        assertTrue(wire.contains("name=\"payload\""))
        assertTrue(wire.contains("name=\"screenshots\""))
        assertTrue(wire.contains("name=\"diagnostic\""))
    }

    @Test fun bodyUsesExactUtf8BytesAndStableMultipartEncoding() {
        fun PreparedFeedbackBody.bytes() = java.io.ByteArrayOutputStream().also(::writeTo).toByteArray()
        val text = """{"title":"测试"}"""
        assertEquals(text.toByteArray().size, prepareFeedbackBody(FeedbackUpload(text, "test", emptyList(), null, 1)).length)
        val draft = FeedbackUpload(text, "test", listOf(FeedbackImage("image/png", byteArrayOf(65), 1, 1)), "诊断", 1)
        val prepared = prepareFeedbackBody(draft)
        assertEquals(listOf(1), prepared.screenshotBytes)
        assertEquals(6, prepared.diagnosticBytes)
        assertEquals(prepared.bytes().size, prepared.length)
        assertArrayEquals(prepared.bytes(), prepareFeedbackBody(draft).bytes())
        assertTrue(prepared.contentType.endsWith(draft.boundary))
    }

    @Test fun verificationLinksMustStayOnTheExpectedHttpsRoute() {
        val path = "/verify/feedback/" + "x".repeat(32)
        assertNotNull(trustedFeedbackVerificationUrl("https://fb.profans.cn$path"))
        for (url in listOf("http://fb.profans.cn$path", "https://fb.profans.cn.evil$path",
            "https://fb.profans.cn$path?next=x", "https://fb.profans.cn/receipt/id#token")
        ) assertNull(trustedFeedbackVerificationUrl(url))
    }
}
