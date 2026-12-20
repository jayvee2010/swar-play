package com.swarplay.game

import android.content.Context
import android.content.Intent
import com.swarplay.adaptive.ActivityKind
import com.swarplay.mediapipe.SwarPlayPracticeActivity
import com.swarplay.practice.PracticeActivity

/** Shared by the launcher and the accessibility bubble. A route never arms a gesture. */
enum class PlayRoute(val kind: ActivityKind, val ropes: Boolean) {
    HAND(ActivityKind.HAND, false),
    HEAD(ActivityKind.HEAD, false),
    WORDS(ActivityKind.WORDS, true),
    RECALL(ActivityKind.RECALL, true),
    TILES_FREE(ActivityKind.FREE, false),
    ROPES_FREE(ActivityKind.FREE, true);

    val game get() = if (ropes) "Cut the Rope" else "2048"

    fun intent(context: Context): Intent = if (ropes) {
        Intent(context, PracticeActivity::class.java).putExtra("activityKind", kind.name)
    } else SwarPlayPracticeActivity.createIntent(context, kind.name)
}

/** Keep the handle inside the visible frame, including after a rotation. */
data class BubblePosition(val x: Int, val y: Int) {
    fun fit(width: Int, height: Int, size: Int, snap: Boolean): BubblePosition {
        val maxX = (width - size).coerceAtLeast(0)
        val bounded = x.coerceIn(0, maxX)
        return BubblePosition(if (!snap) bounded else if (bounded < maxX/2) 0 else maxX,
            y.coerceIn(0, (height-size).coerceAtLeast(0)))
    }
}
