package com.swarplay.game

import com.swarplay.core.GameAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalGameAdapterTest {

    @Test
    fun `2048 Open Fun preset computes valid directional swipes from screen fractions`() {
        val profile = ExternalGameRegistry.game2048OpenFun
        val left = SwipePathCalculator.compute(GameAction.LEFT, profile, 0f, 0f, 1080f, 2400f)
        assertTrue(left.endX < left.startX)
        assertEquals(left.startY, left.endY, 0.01f)

        val right = SwipePathCalculator.compute(GameAction.RIGHT, profile, 0f, 0f, 1080f, 2400f)
        assertTrue(right.endX > right.startX)

        val up = SwipePathCalculator.compute(GameAction.UP, profile, 0f, 0f, 1080f, 2400f)
        assertTrue(up.endY < up.startY)

        val down = SwipePathCalculator.compute(GameAction.DOWN, profile, 0f, 0f, 1080f, 2400f)
        assertTrue(down.endY > down.startY)
    }

    @Test
    fun `candy crush match-3 preset uses shorter tile-to-tile swipe than 2048`() {
        val g2048 = SwipePathCalculator.compute(
            GameAction.RIGHT, ExternalGameRegistry.game2048OpenFun, 0f, 0f, 1080f, 2400f
        )
        val candy = SwipePathCalculator.compute(
            GameAction.RIGHT, ExternalGameRegistry.candyCrushSaga, 0f, 0f, 1080f, 2400f
        )
        val dist2048 = kotlin.math.abs(g2048.endX - g2048.startX)
        val distCandy = kotlin.math.abs(candy.endX - candy.startX)
        assertTrue("Candy Crush swipe ($distCandy) should be shorter than 2048 ($dist2048)", distCandy < dist2048)
    }

    @Test
    fun `bowling preset uses longer vertical swipe than candy crush`() {
        val bowl = SwipePathCalculator.compute(
            GameAction.UP, ExternalGameRegistry.bowling3d, 0f, 0f, 1080f, 2400f
        )
        val candy = SwipePathCalculator.compute(
            GameAction.UP, ExternalGameRegistry.candyCrushSaga, 0f, 0f, 1080f, 2400f
        )
        val bowlDist = kotlin.math.abs(bowl.endY - bowl.startY)
        val candyDist = kotlin.math.abs(candy.endY - candy.startY)
        assertTrue("Bowling swipe ($bowlDist) should be longer than Candy Crush ($candyDist)", bowlDist > candyDist)
        assertEquals(140L, bowl.durationMs)
    }

    @Test
    fun `custom game profile works with any installed package ID`() {
        val custom = ExternalGameRegistry.custom("com.example.mygame", "My Game")
        assertEquals("com.example.mygame", custom.packageName)
        assertEquals("My Game", custom.toCoreProfile().title)
        assertTrue(custom.region.isValid)
    }
}
