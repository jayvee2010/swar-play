package com.swarplay.adaptive

import com.swarplay.core.Cue
import org.junit.Assert.*
import org.junit.Test

class AccessLearnerTest {
    private fun hit(ms: Long) = Trial(Result.HIT,ms)
    private fun clean(ms: Long = 800, effort: Effort = Effort.EASY) = Block(List(3) { hit(ms) },effort)
    private fun mixed(result: Result) = Block(listOf(hit(600),hit(900),Trial(result)),Effort.EASY)
    private val all = Route.entries.toSet()
    private fun suggest(vararg blocks: Block) = AccessLearner.estimate(Route.TOUCH, blocks.toList())!!

    @Test fun coldStartDoesNotGuess() {
        assertNull(AccessLearner.recommend(emptyMap(),all))
    }
    @Test fun unavailableSourceCannotWin() {
        val profiles = mapOf(Route.HEAD to listOf(clean(300)),Route.DIRECT to listOf(clean()))
        assertEquals(Route.DIRECT,AccessLearner.recommend(profiles,setOf(Route.DIRECT))?.route)
        assertNull(AccessLearner.recommend(profiles,emptySet()))
    }
    @Test fun practiceSignalsCannotAlsoSelect() {
        for ((cue,route) in listOf(Cue.HEAD_LEFT to Route.HEAD,Cue.HEAD_RIGHT to Route.EYEBROW,
            Cue.HAND_OPEN to Route.HAND,Cue.WORD to Route.HUM)) {
            val history = mapOf(route to listOf(clean()))
            assertNull(AccessLearner.recommend(history,all,cue))
            assertEquals(route,AccessLearner.recommend(history,all,Cue.RECALL)?.route)
        }
    }
    @Test fun comfortableBeatsFast() {
        val history = mapOf(Route.DIRECT to listOf(clean(220,Effort.MANAGEABLE)),Route.TOUCH to listOf(clean(1300)))
        assertEquals(Route.TOUCH,AccessLearner.recommend(history,all)?.route)
        assertNull(suggest(clean(),clean(300,Effort.TIRING)).suggested)
    }
    @Test fun latestAccidentBlocksDespiteGoodHistory() {
        for (r in listOf(Result.EARLY,Result.WRONG)) {
            val e = suggest(clean(),clean(),mixed(r))
            assertEquals(1,e.unintended)
            assertNull(e.suggested)
        }
    }
    @Test fun tooFewHitsOrSlowResponsesAbstain() {
        assertNull(suggest(Block(listOf(hit(900),Trial(Result.MISS),Trial(Result.MISS)),Effort.EASY)).suggested)
        assertNull(suggest(clean(4800)).suggested)
        assertEquals(0L,AccessLearner.estimate(Route.DIRECT,listOf(clean(4800)))!!.suggested!!.intervalMs)
    }
    @Test fun scanPaceUsesSlowestRecentHitAndBuffer() {
        assertEquals(1300L,suggest(mixed(Result.MISS)).suggested!!.intervalMs)
        assertEquals(600L,suggest(clean(250)).suggested!!.intervalMs)
        assertEquals(2600L,suggest(clean(250),clean(2000)).suggested!!.intervalMs)
    }
    @Test fun recentResultsHaveMoreInfluence() {
        val a = suggest(clean(),mixed(Result.MISS))
        val b = suggest(mixed(Result.MISS),clean())
        assertTrue(a.successMean < b.successMean)
        assertEquals(a.accidentMean,b.accidentMean,0.00001)
        assertEquals(0.8,suggest(clean()).successMean,0.00001)
        assertEquals(0.2,suggest(clean()).accidentMean,0.00001)
    }
    @Test fun learnedAccidentRiskBeatsSpeed() {
        val profiles = mapOf(Route.TOUCH to listOf(clean(),clean()),
            Route.DIRECT to listOf(mixed(Result.EARLY),clean(150)))
        assertEquals(Route.TOUCH,AccessLearner.recommend(profiles,all)?.route)
    }
    @Test fun retainedHistoryIsBoundedAndRoundTrips() {
        val blocks = List(12) { clean(300L+it) }
        assertEquals(blocks.takeLast(6),AccessCodec.decode(AccessCodec.encode(blocks)))
        assertEquals(18,AccessLearner.estimate(Route.TOUCH,blocks)!!.n)
        for (s in listOf("","EASY,HIT:-10","EASY,HIT:0,HIT:0,HIT:0","wrong","x".repeat(1025)))
            assertTrue(AccessCodec.decode(s).isEmpty())
    }
    @Test fun heldPressCountsOnceOnRelease() {
        val p = Probe(Route.DIRECT,1).apply { show(1100) }
        assertNull(p.release())
        p.press(1,1800)
        p.press(0,1900)
        assertNull(p.timeout(9000))
        assertEquals(hit(700),p.release())
        assertNull(p.release())
        assertNull(p.timeout(9000))
    }
    @Test fun earlyWrongAndTimeoutAreSeparate() {
        val p = Probe(Route.TOUCH,1)
        p.press(0,500)
        assertEquals(Result.EARLY,p.release()?.result)
        val q = Probe(Route.DIRECT,1).apply { show(900) }
        q.press(0,1200)
        assertEquals(Result.WRONG,q.release()?.result)
        val r = Probe(Route.TOUCH,1).apply { show(900) }
        assertNull(r.timeout(5700))
        assertEquals(Result.MISS,r.timeout(6000)?.result)
        r.press(0,6200)
        assertNull(r.release())
    }
    @Test fun invalidPacesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { AccessSetting(Route.DIRECT,1000) }
        assertThrows(IllegalArgumentException::class.java) { AccessSetting(Route.TOUCH,0) }
        assertThrows(IllegalArgumentException::class.java) { AccessSetting(Route.HEAD,5001) }
    }
}
