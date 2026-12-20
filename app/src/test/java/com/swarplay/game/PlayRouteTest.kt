package com.swarplay.game

import com.swarplay.adaptive.ActivityKind
import org.junit.Assert.*
import org.junit.Test

class PlayRouteTest {
    @Test fun onlyMovementAndFreePlayUseTheEmbeddedGame() {
        assertEquals(setOf(ActivityKind.HAND, ActivityKind.HEAD, ActivityKind.FREE),
            PlayRoute.entries.filterNot { it.ropes }.map { it.kind }.toSet())
        assertEquals(setOf(ActivityKind.WORDS, ActivityKind.RECALL, ActivityKind.FREE),
            PlayRoute.entries.filter { it.ropes }.map { it.kind }.toSet())
        assertEquals(6,PlayRoute.entries.size)
    }
    @Test fun freePlayIsIndependentOfEveryExercise() {
        for (route in PlayRoute.entries) {
            assertEquals(route.kind == ActivityKind.FREE, route.kind.task == null)
        }
    }
    @Test fun dragIsBoundedAndReleaseSnapsToNearestEdge() {
        val position = BubblePosition(220,500)
        assertEquals(position,position.fit(360,800,60,false))
        assertEquals(BubblePosition(300,500),position.fit(360,800,60,true))
        assertEquals(BubblePosition(0,300),position.fit(800,360,60,true))
        assertEquals(BubblePosition(0,0),BubblePosition(-50,-100).fit(360,800,60,true))
    }
    @Test fun oversizedHandleDoesNotProduceNegativeCoordinates() {
        assertEquals(BubblePosition(0,0),BubblePosition(Int.MAX_VALUE,500).fit(45,50,60,true))
    }
}
