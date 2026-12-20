package com.swarplay.practice

import com.swarplay.core.Cue
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class PracticeTurnTest {
    private val log = mutableListOf<Pair<TurnRecord,String>>()
    private fun session(cue: Cue? = Cue.RECALL, choices: List<Choice> = RopeOpening.pair) =
        PracticeTurn(choices,cue) { r,s -> log.add(r to s); true }.apply { arm(); choose(choices.first().id) }

    @Test fun wrongPictureThenHintPreservesOriginalTargetAndBudget() {
        val t = session()
        t.hideLegend(t.revision)
        t.answer(Symbol.SUN)
        assertNull(t.take(t.revision,true))
        assertEquals("CUT_LEFT",t.selected?.id)
        t.hint()
        t.hideLegend(t.revision)
        t.answer(Symbol.APPLE)
        assertEquals(1,log.size)
        assertEquals("CUT_LEFT",t.take(t.revision,true))
        assertTrue(log.last().first.mismatch)
        assertEquals(1,log.last().first.hints)
        t.finish(t.revision,"completed")
        t.choose("CUT_RIGHT")
        assertNull(t.selected)
        t.arm()
        t.choose("CUT_RIGHT")
        assertNull(t.record?.cue)
        assertEquals(Stage.CONFIRM,t.stage)
    }

    @Test fun rightRopeAlwaysUsesSun() {
        val t = PracticeTurn(RopeOpening.pair,Cue.RECALL) { _,_ -> true }
        t.arm()
        t.choose("CUT_RIGHT")
        t.answer(Symbol.SUN)
        assertEquals(Stage.LEARN,t.stage)
        t.hideLegend(t.revision)
        t.answer(Symbol.SUN)
        assertEquals("CUT_RIGHT", t.take(t.revision,true))
    }

    @Test fun oneRopeHasNoRightAction() {
        val t = session(choices=RopeOpening.single)
        t.hideLegend(t.revision)
        t.answer(Symbol.SUN)
        assertNull(t.take(t.revision,true))
        t.skip()
        assertEquals("CUT_ONLY",t.take(t.revision,true))
    }

    @Test fun uncertainThenManualIsExplicit() {
        val t = session(Cue.WORD)
        repeat(3) { t.hint() }
        t.listen()
        t.result(t.revision,false)
        assertNull(t.take(t.revision,true))
        t.tried()
        assertTrue(t.record!!.unclear)
        assertEquals(Evidence.SELF_REPORTED,t.record?.evidence)
        assertEquals(3,t.record?.hints)
        assertEquals("CUT_LEFT",t.take(t.revision,true))
    }

    @Test fun staleAudioAfterSkipCannotChangeEvidence() {
        val t = session(Cue.WORD)
        t.listen()
        val old = t.revision
        t.skip()
        t.result(old,true)
        assertEquals(Evidence.SKIPPED,t.record?.evidence)
        assertNull(t.take(old,true))
        assertEquals("CUT_LEFT",t.take(t.revision,true))
    }

    @Test fun stopInvalidatesAudioAndSelection() {
        val t = session(Cue.WORD)
        t.listen()
        val old = t.revision
        t.stop()
        t.result(old,true)
        t.arm()
        assertNull(t.take(old,true))
        assertNull(t.selected)
        assertEquals(Stage.STOPPED,t.stage)
    }

    @Test fun onlyOneSendAndOneResult() {
        val t = session(Cue.WORD)
        t.listen()
        t.result(t.revision,true)
        assertEquals(Stage.CONFIRM,t.stage)
        val token = t.revision
        assertNotNull(t.take(token,true))
        assertNull(t.take(token,true))
        val flight = t.revision
        t.finish(flight,"timeout")
        t.finish(flight,"completed")
        assertEquals("timeout",log.last().second)
        assertEquals(Stage.RESET,t.stage)
    }

    @Test fun staleSceneRejectsFreePlay() {
        val t = session(null)
        assertNull(t.take(t.revision,false))
        assertNull(t.take(t.revision,true))
    }
    @Test fun controlChangeRequiresNewArmAndPreservesUnusedPrompt() {
        val t = PracticeTurn(RopeOpening.single,Cue.WORD) { _,_ -> true }
        t.arm()
        t.disarmSelection()
        t.choose("CUT_ONLY")
        assertEquals(Stage.CHECK,t.stage)
        assertNull(t.selected)
        t.arm()
        t.choose("CUT_ONLY")
        assertEquals(Stage.WORD,t.stage)
        assertNull(t.remaining)
    }

    @Test fun cancellationNeverRestoresPrompt() {
        val t = session()
        val old = t.revision
        t.endPractice()
        t.hideLegend(old)
        t.arm()
        t.choose("CUT_RIGHT")
        assertNull(t.record?.cue)
        assertEquals(Stage.CONFIRM,t.stage)
    }

    @Test fun failedReservationStopsBeforeShowingCue() {
        val t = PracticeTurn(RopeOpening.single,Cue.WORD) { _,_ -> false }
        t.arm()
        t.choose("CUT_ONLY")
        assertEquals(Stage.STOPPED,t.stage)
    }

    @Test fun rejectOutOfBoundsAndDegeneratePaths() {
        assertFalse(Stroke(.1f,.1f,.1f,.1f).safe())
        assertFalse(Stroke(.1f,.1f,Float.NaN,.5f).safe())
        assertFalse(Stroke(.1f,.1f,.4f,1.1f).safe())
        assertTrue(Stroke(.2f,.5f,.4f,.5f).safe())
    }

    @Test fun silenceClippingAndLoudBackgroundAbstain() {
        assertNull(Cepstra.extract(ShortArray(48000),0.0))
        assertNull(Cepstra.extract(ShortArray(48000) { Short.MAX_VALUE },1.0))
        assertNull(Cepstra.extract(tone(400),8000.0))
    }
    private fun tone(hz: Int) = ShortArray(16000) { i ->
        if (i in 3000..11000) (6000*sin(2*PI*i*hz/16000)).toInt().toShort() else 0
    }
    @Test fun syntheticFeatureSeparationAndOverlap() {
        val a = Cepstra.extract(tone(400),5.0)!!
        val b = Cepstra.extract(tone(1400),5.0)!!
        val samples = listOf(a,a,a)
        assertNull(PersonalWord.train(samples,a))
        assertNull(PersonalWord.train(samples.take(2),b))
        val model = PersonalWord.train(samples,b)!!
        assertTrue(model.matches(a))
        assertFalse(model.matches(b))
        assertFalse(model.matches(null))
    }
    @Test fun warpingHandlesRepeatedFrames() {
        val a = listOf(doubleArrayOf(1.0), doubleArrayOf(4.0))
        assertEquals(0.0,PersonalWord.distance(a,a+a.last()),.000001)
    }
}
