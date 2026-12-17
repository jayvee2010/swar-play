package com.swarplay.core

import org.junit.Assert.*
import org.junit.Test

class UploadResponseTest {
    @Test fun parsesAcceptedUpload() {
        val outcome = UploadResponse.parse(201, """{"added":2,"duplicates":1,"total":3}""")
        assertTrue(outcome.accepted)
        assertEquals(2, outcome.added)
        assertEquals(1, outcome.duplicates)
        assertEquals(3, outcome.total)
        assertEquals("Uploaded to backend: 2 new, 1 duplicate(s), 3 stored in total.", outcome.message)
    }

    @Test fun parsesPrettyPrintedAcceptedUpload() {
        val outcome = UploadResponse.parse(201, "{\n  \"added\": 0,\n  \"duplicates\": 5,\n  \"total\": 5\n}\n")
        assertTrue(outcome.accepted)
        assertEquals(0, outcome.added)
        assertEquals(5, outcome.duplicates)
        assertEquals(5, outcome.total)
    }

    @Test fun parsesRejectedHistoryWithBackendReason() {
        val outcome = UploadResponse.parse(400, """{"error":"session: 'prompts_used' must not be negative"}""")
        assertFalse(outcome.accepted)
        assertEquals("Backend rejected the history: session: 'prompts_used' must not be negative.", outcome.message)
    }

    @Test fun parsesRejectedHistoryWithoutReadableBody() {
        val outcome = UploadResponse.parse(400, "<html>Bad Request</html>")
        assertFalse(outcome.accepted)
        assertEquals("Backend rejected the history: invalid payload.", outcome.message)
    }

    @Test fun parsesUnauthorized() {
        val outcome = UploadResponse.parse(401, """{"error":"missing or invalid bearer token"}""")
        assertFalse(outcome.accepted)
        assertEquals("Backend requires a valid token (HTTP 401).", outcome.message)
    }

    @Test fun parsesTooLarge() {
        val outcome = UploadResponse.parse(413, """{"error":"request body exceeds 1000000 bytes"}""")
        assertFalse(outcome.accepted)
        assertEquals("Backend rejected the history as too large (HTTP 413).", outcome.message)
    }

    @Test fun parsesUnexpectedStatus() {
        val outcome = UploadResponse.parse(500, "internal server error")
        assertFalse(outcome.accepted)
        assertEquals("Unexpected backend response (HTTP 500).", outcome.message)
    }

    @Test fun rejectsAcceptedStatusWithUnrecognisedBody() {
        val outcome = UploadResponse.parse(201, """{"ok":true}""")
        assertFalse(outcome.accepted)
        assertEquals("Backend answered HTTP 201 but the response was not understood.", outcome.message)
    }

    @Test fun rejectsAcceptedStatusWithNonJsonBody() {
        val outcome = UploadResponse.parse(200, "OK")
        assertFalse(outcome.accepted)
        assertEquals("Backend answered HTTP 200 but the response was not understood.", outcome.message)
    }
}
