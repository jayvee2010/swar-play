package com.swarplay.core

import org.junit.Assert.*
import org.junit.Test

class RehabPlanJsonTest {
    @Test fun writesTheCanonicalDocument() {
        assertEquals(
            """{"schema":"swarplay.rehab-plan","version":1,"exercise":"RECALL","prompt_limit":8,"rest_every":4,"rest_seconds":10}""",
            RehabPlanJson.write(RehabPlanJson.DEFAULT)
        )
    }

    @Test fun defaultMatchesTheDocumentedDefaults() {
        assertEquals(Cue.RECALL, RehabPlanJson.DEFAULT.exercise)
        assertEquals(8, RehabPlanJson.DEFAULT.promptLimit)
        assertEquals(4, RehabPlanJson.DEFAULT.restEvery)
        assertEquals(10, RehabPlanJson.DEFAULT.restSeconds)
    }

    @Test fun roundTripsEverySupportedExercise() {
        val handOpen = RehabPlan(Cue.HAND_OPEN, promptLimit = 12, restEvery = 3, restSeconds = 45)
        assertEquals(handOpen, RehabPlanJson.read(RehabPlanJson.write(handOpen)))
        assertEquals(RehabPlanJson.DEFAULT, RehabPlanJson.read(RehabPlanJson.write(RehabPlanJson.DEFAULT)))
    }

    @Test fun acceptsPlansAtEveryRangeBoundary() {
        val minimum = RehabPlan(Cue.RECALL, promptLimit = 1, restEvery = 0, restSeconds = 0)
        assertEquals(minimum, RehabPlanJson.read(RehabPlanJson.write(minimum)))
        val maximum = RehabPlan(
            Cue.HAND_OPEN,
            promptLimit = RehabPlanJson.PROMPT_LIMIT_RANGE.last,
            restEvery = RehabPlanJson.REST_EVERY_RANGE.last,
            restSeconds = RehabPlanJson.REST_SECONDS_RANGE.last
        )
        assertEquals(maximum, RehabPlanJson.read(RehabPlanJson.write(maximum)))
    }

    @Test fun acceptsPrettyPrintedDocuments() {
        val document = """
            {
              "schema": "swarplay.rehab-plan",
              "version": 1,
              "exercise": "HAND_OPEN",
              "prompt_limit": 12,
              "rest_every": 3,
              "rest_seconds": 45
            }
        """.trimIndent()
        assertEquals(RehabPlan(Cue.HAND_OPEN, 12, 3, 45), RehabPlanJson.read(document))
    }

    @Test fun rejectsUnknownFields() {
        assertRejected(RehabPlanJson.write(RehabPlanJson.DEFAULT).replace("\"version\":1,", "\"version\":1,\"package\":\"com.example\","))
    }

    @Test fun rejectsMissingFields() {
        assertRejected("""{"schema":"swarplay.rehab-plan","version":1,"exercise":"RECALL","prompt_limit":8,"rest_every":4}""")
    }

    @Test fun rejectsUnsupportedSchema() {
        assertRejected(RehabPlanJson.write(RehabPlanJson.DEFAULT).replace("swarplay.rehab-plan", "swarplay.other"))
    }

    @Test fun rejectsUnsupportedVersion() {
        assertRejected(RehabPlanJson.write(RehabPlanJson.DEFAULT).replace("\"version\":1", "\"version\":2"))
    }

    @Test fun rejectsTouchAsAnExercise() {
        assertRejected(RehabPlanJson.write(RehabPlanJson.DEFAULT).replace("\"RECALL\"", "\"TOUCH\""))
    }

    @Test fun rejectsUnknownExercise() {
        assertRejected(RehabPlanJson.write(RehabPlanJson.DEFAULT).replace("\"RECALL\"", "\"THERAPY\""))
    }

    @Test fun rejectsOutOfRangeValues() {
        val base = RehabPlanJson.write(RehabPlanJson.DEFAULT)
        assertRejected(base.replace("\"prompt_limit\":8", "\"prompt_limit\":0"))
        assertRejected(base.replace("\"prompt_limit\":8", "\"prompt_limit\":101"))
        assertRejected(base.replace("\"rest_every\":4", "\"rest_every\":-1"))
        assertRejected(base.replace("\"rest_every\":4", "\"rest_every\":101"))
        assertRejected(base.replace("\"rest_seconds\":10", "\"rest_seconds\":-5"))
        assertRejected(base.replace("\"rest_seconds\":10", "\"rest_seconds\":601"))
        assertRejected(base.replace("\"rest_seconds\":10", "\"rest_seconds\":4294967306"))
    }

    @Test fun rejectsMistypedValues() {
        val base = RehabPlanJson.write(RehabPlanJson.DEFAULT)
        assertRejected(base.replace("\"prompt_limit\":8", "\"prompt_limit\":\"8\""))
        assertRejected(base.replace("\"prompt_limit\":8", "\"prompt_limit\":8.5"))
        assertRejected(base.replace("\"exercise\":\"RECALL\"", "\"exercise\":7"))
        assertRejected(base.replace("\"version\":1", "\"version\":\"1\""))
    }

    @Test fun rejectsMalformedJsonAndNonObjects() {
        assertRejected("{")
        assertRejected("[]")
        assertRejected(RehabPlanJson.write(RehabPlanJson.DEFAULT) + "}")
    }

    @Test fun writeRefusesPlansOutsideTheSupportedRanges() {
        assertThrows { RehabPlanJson.write(RehabPlan(Cue.RECALL, promptLimit = 101, restEvery = 4, restSeconds = 10)) }
        assertThrows { RehabPlanJson.write(RehabPlan(Cue.RECALL, promptLimit = 8, restEvery = -1, restSeconds = 10)) }
        assertThrows { RehabPlanJson.write(RehabPlan(Cue.RECALL, promptLimit = 8, restEvery = 4, restSeconds = 601)) }
    }

    private fun assertRejected(document: String) {
        try {
            RehabPlanJson.read(document)
            fail("expected an IllegalArgumentException for: $document")
        } catch (expected: IllegalArgumentException) {
            // Expected.
        }
    }

    private fun assertThrows(block: () -> Unit) {
        try {
            block()
            fail("expected an IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Expected.
        }
    }
}
