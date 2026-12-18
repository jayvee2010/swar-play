package com.swarplay.core

import org.junit.Assert.*
import org.junit.Test

class UploadTargetTest {
    @Test fun parsesHttpUrlWithPort() {
        val target = UploadTarget.parse("http://10.0.2.2:8787")
        assertNotNull(target)
        assertEquals("http://10.0.2.2:8787", target!!.baseUrl)
        assertEquals("http://10.0.2.2:8787/api/v1/sessions", target.sessionsEndpoint)
        assertNull(target.token)
    }

    @Test fun parsesHttpsUrl() {
        val target = UploadTarget.parse("https://clinic.example.org")
        assertEquals("https://clinic.example.org/api/v1/sessions", target!!.sessionsEndpoint)
    }

    @Test fun stripsTrailingSlashesAndSurroundingWhitespace() {
        val target = UploadTarget.parse("  http://192.168.1.20:8787///  ")
        assertEquals("http://192.168.1.20:8787", target!!.baseUrl)
        assertEquals("http://192.168.1.20:8787/api/v1/sessions", target.sessionsEndpoint)
    }

    @Test fun keepsTokenAndTrimsIt() {
        val target = UploadTarget.parse("http://localhost:8787", "  secret-token ")
        assertEquals("secret-token", target!!.token)
    }

    @Test fun blankTokenBecomesNull() {
        assertNull(UploadTarget.parse("http://localhost:8787", "   ")!!.token)
    }

    @Test fun rejectsBlankInput() {
        assertNull(UploadTarget.parse(""))
        assertNull(UploadTarget.parse("   "))
        assertNull(UploadTarget.parse("///"))
    }

    @Test fun rejectsOtherSchemes() {
        assertNull(UploadTarget.parse("ftp://example.org"))
        assertNull(UploadTarget.parse("ws://example.org"))
        assertNull(UploadTarget.parse("example.org:8787"))
    }

    @Test fun rejectsUrlsWithoutAHost() {
        assertNull(UploadTarget.parse("http://"))
        assertNull(UploadTarget.parse("https:///path"))
    }

    @Test fun rejectsUrlsContainingSpaces() {
        assertNull(UploadTarget.parse("http://exa mple.org"))
    }

    @Test fun rejectsUnparseableUrl() {
        assertNull(UploadTarget.parse("http://[::1"))
    }
}
