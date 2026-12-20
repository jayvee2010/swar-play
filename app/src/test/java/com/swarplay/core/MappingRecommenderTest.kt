package com.swarplay.core

import org.junit.Assert.*
import org.junit.Test

class MappingRecommenderTest {
    @Test fun repeatedMeasurementsCannotAssignOneCueToMultipleActions() {
        val caps = listOf(
            Capability(Cue.HUM, .95, .1, .01),
            Capability(Cue.HUM, .90, .2, .02),
            Capability(Cue.EYEBROW, .85, .2, .02)
        )
        val result = MappingRecommender.recommend(caps,
            listOf(GameAction.LEFT, GameAction.LEFT, GameAction.RIGHT, GameAction.UP))
        assertEquals(2, result.size)
        assertEquals(result.size, result.map { it.cue }.distinct().size)
        assertEquals(result.size, result.map { it.action }.distinct().size)
    }

    @Test fun excludesUnreliableOrNotPermitted() {
        val caps = listOf(
            Capability(Cue.HAND_OPEN, .4, .3, .1),
            Capability(Cue.HUM, .98, .1, .01, permitted = false),
            Capability(Cue.EYEBROW, .9, .2, .02)
        )
        val result = MappingRecommender.recommend(caps, listOf(GameAction.LEFT, GameAction.RIGHT))
        assertEquals(listOf(Mapping(GameAction.LEFT, Cue.EYEBROW)), result)
    }

    @Test fun distinctCuesAndFrequencyPreference() {
        val caps = listOf(
            Capability(Cue.HAND_OPEN, .95, .9, .05),
            Capability(Cue.EYEBROW, .91, .1, .05)
        )
        val result = MappingRecommender.recommend(caps, listOf(GameAction.LEFT, GameAction.RIGHT),
            mapOf(GameAction.LEFT to 1.0, GameAction.RIGHT to 0.1))
        assertEquals(Cue.EYEBROW, result.first().cue)
        assertNotEquals(result.first().cue, result.last().cue)
    }
}
