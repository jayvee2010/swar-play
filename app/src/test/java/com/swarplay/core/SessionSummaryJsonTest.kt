package com.swarplay.core

import org.junit.Assert.*
import org.junit.Test

/**
 * Pins the wire format shared with the standalone service in `backend/`.
 * The expected document below is duplicated as `backend/fixtures/sample-export.json`;
 * changing it requires updating both sides and the schema version.
 */
class SessionSummaryJsonTest {
    private val sample = SessionSummary(
        id = "s1", mode = PlayMode.REHABILITATION,
        startedAtMillis = 1_000L, endedAtMillis = 4_000L,
        promptsUsed = 3, confirmedPracticeCues = 2,
        skippedPracticeCues = 1, uncertainPracticeCues = 0, approvedMoves = 4,
        completedMoves = 3, cancelledMoves = 1
    )

    private val expectedDocument =
        """{"schema":"swarplay.session-history","version":2,"exported_at":1765000000000,""" +
            """"sessions":[{"id":"s1","mode":"REHABILITATION","started_at":1000,"ended_at":4000,""" +
            """"prompts_used":3,"confirmed_cues":2,"skipped_cues":1,"uncertain_cues":0,""" +
            """"approved_moves":4,"completed_moves":3,"cancelled_moves":1}]}"""

    @Test fun writesTheVersionedContractDocument() {
        assertEquals(expectedDocument, SessionSummaryJson.write(listOf(sample), 1_765_000_000_000L))
    }

    @Test fun roundTripsEverySession() {
        val restored = SessionSummaryJson.read(expectedDocument)
        assertEquals(listOf(sample), restored)
    }

    @Test fun readsAnEmptyHistory() {
        val document = SessionSummaryJson.write(emptyList(), 1L)
        assertEquals("""{"schema":"swarplay.session-history","version":2,"exported_at":1,"sessions":[]}""", document)
        assertEquals(emptyList<SessionSummary>(), SessionSummaryJson.read(document))
    }

    @Test fun roundTripsIdsThatNeedEscaping() {
        val tricky = sample.copy(id = "id with \"quote\", \\slash\\ and\nnewline")
        val restored = SessionSummaryJson.read(SessionSummaryJson.write(listOf(tricky), 1L))
        assertEquals(listOf(tricky), restored)
    }

    @Test fun rejectsIntegerCountersThatWouldOverflow() {
        // 2^32 + 1 would silently truncate to 1 if cast straight to Int.
        assertRejected(expectedDocument.replace("\"prompts_used\":3", "\"prompts_used\":4294967297"))
        assertRejected(expectedDocument.replace("\"approved_moves\":4", "\"approved_moves\":2147483648"))
    }

    @Test fun acceptsCountersAtTheIntLimit() {
        val maxed = sample.copy(approvedMoves = Int.MAX_VALUE)
        val restored = SessionSummaryJson.read(SessionSummaryJson.write(listOf(maxed), 1L))
        assertEquals(listOf(maxed), restored)
    }

    @Test fun ignoresUnknownTopLevelKeysForForwardCompatibility() {
        val document = expectedDocument
            .replace("\"version\":2,", "\"version\":2,\"future_field\":{\"a\":1},")
        assertEquals(listOf(sample), SessionSummaryJson.read(document))
    }

    @Test fun rejectsUnknownSessionFields() {
        assertRejected(expectedDocument.replace("\"id\":\"s1\"", "\"id\":\"s1\",\"package\":\"com.example\""))
    }

    @Test fun rejectsMissingSessionFields() {
        assertRejected(expectedDocument.replace(""","prompts_used":3""", ""))
    }

    @Test fun rejectsUnsupportedSchema() {
        assertRejected(expectedDocument.replace("swarplay.session-history", "swarplay.other"))
    }

    @Test fun rejectsUnsupportedVersion() {
        assertRejected(expectedDocument.replace("\"version\":2", "\"version\":3"))
    }

    @Test fun rejectsVersionOneDocumentsInsteadOfGuessingOutcomes() {
        assertRejected(expectedDocument.replace("\"version\":2", "\"version\":1"))
    }

    @Test fun rejectsOutcomeCountersThatExceedApprovedMoves() {
        assertRejected(
            expectedDocument.replace(
                "\"completed_moves\":3,\"cancelled_moves\":1",
                "\"completed_moves\":4,\"cancelled_moves\":1"
            )
        )
    }

    @Test fun rejectsUnknownMode() {
        assertRejected(expectedDocument.replace("REHABILITATION", "THERAPY"))
    }

    @Test fun rejectsNegativeCounters() {
        assertRejected(expectedDocument.replace("\"prompts_used\":3", "\"prompts_used\":-1"))
    }

    @Test fun rejectsEndBeforeStart() {
        assertRejected(expectedDocument.replace("\"started_at\":1000,\"ended_at\":4000", "\"started_at\":4000,\"ended_at\":1000"))
    }

    @Test fun rejectsMalformedJson() {
        assertRejected("""{"schema":"swarplay.session-history","version":2,"sessions":[}""")
    }

    @Test fun rejectsNonObjectDocuments() {
        assertRejected("""[{"id":"s1"}]""")
    }

    @Test fun rejectsTrailingContent() {
        assertRejected(expectedDocument + "}")
    }

    private fun assertRejected(document: String) {
        try {
            SessionSummaryJson.read(document)
            fail("expected an IllegalArgumentException for: $document")
        } catch (expected: IllegalArgumentException) {
            // Expected.
        }
    }
}
