package com.swarplay.game

import com.swarplay.core.GameAction
import com.swarplay.core.GameProfile

/**
 * Normalised screen-fraction board region in [0f, 1f].
 * Never relies on hardcoded pixel values so one profile adapts across phone resolutions.
 */
data class BoardRegionFraction(
    val left: Float = 0.08f,
    val top: Float = 0.25f,
    val right: Float = 0.92f,
    val bottom: Float = 0.78f
) {
    val isValid: Boolean
        get() = left in 0f..1f &&
            right in 0f..1f &&
            top in 0f..1f &&
            bottom in 0f..1f &&
            right - left > 0.2f &&
            bottom - top > 0.2f
}

/**
 * Reusable configuration for ANY swipe-driven pre-existing Android game
 * (2048, Candy Crush, Subway Surfers, or any custom package).
 *
 * Keeps game geometry and swipe timing decoupled from Hand/Head/Words/Recall modules.
 */
data class ExternalGameProfile(
    val packageName: String,
    val title: String,
    val region: BoardRegionFraction = BoardRegionFraction(),
    /** Fraction of the board width/height spanned by a single swipe (e.g. shorter for match-3). */
    val swipeSpanFraction: Float = 0.44f,
    val swipeDurationMs: Long = 200L,
    val supportedActions: Set<GameAction> = GameAction.entries.toSet(),
    val notes: String = ""
) {
    init {
        require(region.isValid) { "Board region fractions must be valid and > 0.2 wide/tall" }
        require(swipeSpanFraction in 0.1f..0.8f) { "swipeSpanFraction must be in 0.1..0.8" }
        require(swipeDurationMs in 50L..800L) { "swipeDurationMs must be in 50..800 ms" }
    }

    fun toCoreProfile(): GameProfile = GameProfile(
        packageName = packageName,
        title = title,
        supportedActions = supportedActions
    )
}

data class ComputedSwipe(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val durationMs: Long
)

/**
 * Pure Kotlin swipe path calculator reusable across all screen resolutions and games.
 */
object SwipePathCalculator {
    fun compute(
        action: GameAction,
        profile: ExternalGameProfile,
        originX: Float,
        originY: Float,
        containerWidth: Float,
        containerHeight: Float
    ): ComputedSwipe {
        val leftPx = originX + profile.region.left * containerWidth
        val rightPx = originX + profile.region.right * containerWidth
        val topPx = originY + profile.region.top * containerHeight
        val bottomPx = originY + profile.region.bottom * containerHeight
        val cx = (leftPx + rightPx) / 2f
        val cy = (topPx + bottomPx) / 2f
        val halfDx = (rightPx - leftPx) * (profile.swipeSpanFraction / 2f)
        val halfDy = (bottomPx - topPx) * (profile.swipeSpanFraction / 2f)

        return when (action) {
            GameAction.LEFT -> ComputedSwipe(cx + halfDx, cy, cx - halfDx, cy, profile.swipeDurationMs)
            GameAction.RIGHT -> ComputedSwipe(cx - halfDx, cy, cx + halfDx, cy, profile.swipeDurationMs)
            GameAction.UP -> ComputedSwipe(cx, cy + halfDy, cx, cy - halfDy, profile.swipeDurationMs)
            GameAction.DOWN -> ComputedSwipe(cx, cy - halfDy, cx, cy + halfDy, profile.swipeDurationMs)
        }
    }
}

/**
 * Built-in starter profiles for testing SwarPlay across different genres of pre-existing games.
 * Players or teammates can also build a custom profile for any installed package ID.
 */
object ExternalGameRegistry {
    val game2048OpenFun = ExternalGameProfile(
        packageName = "org.andstatus.game2048",
        title = "2048 Open Fun Game",
        region = BoardRegionFraction(left = 0.06f, top = 0.28f, right = 0.94f, bottom = 0.78f),
        swipeSpanFraction = 0.50f,
        swipeDurationMs = 180L,
        notes = "Turn-based portrait 4x4 grid. Recommended primary test game."
    )

    val game2048Classic = ExternalGameProfile(
        packageName = "com.androbaby.game2048",
        title = "2048 (Classic)",
        region = BoardRegionFraction(left = 0.06f, top = 0.26f, right = 0.94f, bottom = 0.78f),
        swipeSpanFraction = 0.50f,
        swipeDurationMs = 180L,
        notes = "Standard turn-based 2048 grid."
    )

    val candyCrushSaga = ExternalGameProfile(
        packageName = "com.king.candycrushsaga",
        title = "Candy Crush Saga",
        region = BoardRegionFraction(left = 0.05f, top = 0.22f, right = 0.95f, bottom = 0.78f),
        swipeSpanFraction = 0.16f,
        swipeDurationMs = 160L,
        notes = "Match-3 grid uses a shorter tile-to-tile swipe inside the active board."
    )

    val subwaySurfers = ExternalGameProfile(
        packageName = "com.kiloo.subwaysurf",
        title = "Subway Surfers",
        region = BoardRegionFraction(left = 0.10f, top = 0.30f, right = 0.90f, bottom = 0.80f),
        swipeSpanFraction = 0.40f,
        swipeDurationMs = 120L,
        notes = "Fast lane/jump/roll swipes. Experimental for real-time games."
    )

    val bowling3d = ExternalGameProfile(
        packageName = "com.miniclip.bowlingking",
        title = "Bowling (long release swipe)",
        region = BoardRegionFraction(left = 0.15f, top = 0.25f, right = 0.85f, bottom = 0.85f),
        swipeSpanFraction = 0.62f,
        swipeDurationMs = 140L,
        notes = "Long vertical release swipe for bowling games. Edit package ID if using another bowling app."
    )

    val presets: List<ExternalGameProfile> = listOf(
        game2048OpenFun,
        game2048Classic,
        candyCrushSaga,
        subwaySurfers,
        bowling3d
    )

    fun custom(packageName: String, title: String = packageName): ExternalGameProfile =
        ExternalGameProfile(
            packageName = packageName.trim(),
            title = title.ifBlank { packageName.trim() },
            region = BoardRegionFraction(),
            swipeSpanFraction = 0.44f,
            swipeDurationMs = 180L,
            notes = "Custom user-entered game profile."
        )
}

/**
 * Unified interface that ALL four practice modules (Hand, Head, Words, Attention & Recall)
 * can use to confirm a pending player-chosen move on ANY external game without calling
 * Android AccessibilityService.dispatchGesture() directly.
 */
interface ExternalGameBridge {
    fun confirmExternalPracticeCue(): Boolean
    fun skipExternalPracticeCue(): Boolean
}
