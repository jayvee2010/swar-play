package com.swarplay.game

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.swarplay.core.*
import com.swarplay.data.SessionSummaryStore

/**
 * Explicitly user-enabled cross-app input bridge. No autonomous gameplay:
 * the player selects a direction and explicitly confirms or skips a practice prompt.
 * Recognition is not connected in this milestone.
 */
class SwarAccessibilityService : AccessibilityService(), ExternalGameBridge {
    companion object {
        @Volatile var active: SwarAccessibilityService? = null
            private set
    }

    val session = SessionController()
    private var allowedProfile: GameProfile? = null
    private var activeExternalConfig: ExternalGameProfile? = null
    private var foregroundPackage: String? = null
    private var gestureInFlight = false
    private var demoBoardRegion: Rect? = null
    private var stopListener: (() -> Unit)? = null

    fun setDemoStopListener(listener: (() -> Unit)?) {
        stopListener = listener
    }
    private var wm: WindowManager? = null
    private var overlay: View? = null
    private var status: TextView? = null
    private var actionLabel: TextView? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = this
    }

    fun begin(profile: GameProfile, mode: PlayMode, plan: RehabPlan?) {
        stopControls()
        allowedProfile = profile
        activeExternalConfig = null
        demoBoardRegion = null
        session.start(mode, plan)
        showOverlay()
        refreshOverlay("Select a move. The game must be foreground.")
    }

    /**
     * Universal entry point for ANY pre-existing external Android game
     * (2048 Open Fun Game, Candy Crush Saga, Subway Surfers, or custom packages).
     */
    fun beginExternalGame(config: ExternalGameProfile, mode: PlayMode, plan: RehabPlan?) {
        stopControls()
        allowedProfile = config.toCoreProfile()
        activeExternalConfig = config
        demoBoardRegion = null
        session.start(mode, plan)
        showOverlay()
        refreshOverlay("Ready for ${config.title}. Open the game to play.")
    }

    /** Unified confirmation hook callable by Hand, Head, Words, or Recall modules. */
    override fun confirmExternalPracticeCue(): Boolean {
        if (!gameIsReady() || session.state != SessionController.State.AWAITING_CUE) return false
        return dispatchApproved(session.confirm(RecognitionStatus.DETECTED))
    }

    override fun skipExternalPracticeCue(): Boolean {
        if (!gameIsReady() || session.state != SessionController.State.AWAITING_CUE) return false
        return dispatchApproved(session.skipAndMove())
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            foregroundPackage = event.packageName?.toString()
        }
    }

    override fun onInterrupt() = stopControls()

    override fun onDestroy() {
        stopControls()
        active = null
        super.onDestroy()
    }

    fun stopControls() {
        savePracticeSummary()
        session.stop()
        stopListener?.invoke()
        allowedProfile = null
        activeExternalConfig = null
        demoBoardRegion = null
        foregroundPackage = null
        removeOverlay()
    }

    /** Locally stored aggregate practice events, not exercise-quality measurements. */
    private fun savePracticeSummary() {
        if (session.state == SessionController.State.STOPPED ||
            (session.promptsUsed == 0 && session.approvedMoves == 0)) return
        val summary = SessionSummary.from(session, endedAtMillis = System.currentTimeMillis())
        SessionSummaryStore(this).append(summary)
    }

    private fun showOverlay() {
        removeOverlay()
        val manager = getSystemService(WINDOW_SERVICE) as WindowManager
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 8, 12, 8)
            setBackgroundColor(0xF0222939.toInt())
        }
        status = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 12f
            panel.addView(this)
        }
        actionLabel = TextView(this).apply {
            setTextColor(0xFFD9F970.toInt())
            textSize = 12f
            panel.addView(this)
        }
        val directions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((label, action) in listOf(
            "←" to GameAction.LEFT, "↑" to GameAction.UP,
            "↓" to GameAction.DOWN, "→" to GameAction.RIGHT
        )) {
            directions.addView(controlButton(label) {
                if (gameIsReady()) {
                    val chosen = session.choose(action)
                    refreshOverlay(if (chosen) "Selected ${action.name}." else "Wait for rest or resume.")
                } else refreshOverlay("Game not foreground; no practice prompt issued.")
            })
        }
        panel.addView(directions)
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(controlButton("Move / confirm") {
            if (!gameIsReady()) {
                refreshOverlay("Game not foreground; prompt preserved.")
            } else if (session.state == SessionController.State.AWAITING_CUE &&
                session.activeExercise == Cue.RECALL) {
                refreshOverlay("Complete the on-screen memory task or skip practice.")
            } else {
                val action = if (session.state == SessionController.State.AWAITING_CUE)
                    session.confirm(RecognitionStatus.DETECTED) else session.accessibleMove()
                dispatchApproved(action)
            }
        })
        controls.addView(controlButton("Skip") {
            if (gameIsReady()) dispatchApproved(session.skipAndMove())
            else refreshOverlay("Game not foreground; prompt preserved.")
        })
        panel.addView(controls)
        val safety = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        safety.addView(controlButton("Pause / resume") {
            if (session.state == SessionController.State.PAUSED) session.resume() else session.pause()
            refreshOverlay("Practice state updated.")
        })
        safety.addView(controlButton("STOP") { stopControls() })
        panel.addView(safety)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 40
        }
        manager.addView(panel, params)
        wm = manager
        overlay = panel
    }

    private fun controlButton(label: String, click: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 11f
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setOnClickListener { click() }
        }

    private fun refreshOverlay(message: String) {
        session.updateRest()
        val timeRemaining = session.restUntilMillis?.let {
            ((it - System.currentTimeMillis()).coerceAtLeast(0L) + 999) / 1000L
        }
        status?.text = when (session.state) {
            SessionController.State.RESTING -> "Rest: ${timeRemaining ?: 0}s remaining"
            SessionController.State.AWAITING_CUE ->
                if (session.activeExercise == Cue.RECALL) "Recall: use the memory task in game."
                else "Practice cue pending (manual simulation)"
            SessionController.State.FREE_PLAY -> "Free play — no exercises required"
            SessionController.State.PAUSED -> "Paused — no moves sent"
            SessionController.State.STOPPED -> "Stopped"
            else -> message
        }
        actionLabel?.text = "Selected: ${session.pendingAction ?: "none"}  |  " +
            "prompts: ${session.promptsUsed}  |  sent: ${session.completedMoves}  " +
            "failed: ${session.cancelledMoves}"
    }

    /** Board bounds are supplied by its actual Android view layout. */
    fun setDemoBoardRegion(rect: Rect) {
        if (allowedProfile?.packageName == packageName && rect.width() > 100 && rect.height() > 100) {
            demoBoardRegion = Rect(rect)
        }
    }

    /** An incorrect recall answer cannot generate a swipe. */
    fun confirmRecall(answer: GameAction): Boolean {
        if (!gameIsReady() || session.activeExercise != Cue.RECALL ||
            session.state != SessionController.State.AWAITING_CUE ||
            session.pendingAction != answer) return false
        return dispatchApproved(session.confirm(RecognitionStatus.DETECTED))
    }

    /** Live tone control for Accessibility Mode only; never validates a therapy exercise. */
    fun confirmFromVocalCue(): Boolean {
        if (session.mode != PlayMode.ACCESSIBILITY ||
            !gameIsReady() || session.pendingAction == null) return false
        return dispatchApproved(session.accessibleMove())
    }

    /**
     * Live head-turn input for the built-in playground only. External games
     * require explicit game profiles and foreground-camera lifecycle work.
     */
    fun moveFromHeadTurn(action: GameAction): Boolean {
        if (session.mode != PlayMode.ACCESSIBILITY ||
            allowedProfile?.packageName != packageName || !gameIsReady()) return false
        if (!session.choose(action)) return false
        return dispatchApproved(session.accessibleMove())
    }

    private fun gameIsReady(): Boolean =
        allowedProfile?.packageName == foregroundPackage &&
            !gestureInFlight && session.state != SessionController.State.STOPPED &&
            session.state != SessionController.State.PAUSED

    /**
     * Returns false unless the approved package is actually foreground.
     * The overlay's button press alone is never sufficient authority.
     *
     * Every non-null [action] here was already counted in `approvedMoves` by the session
     * policy, so every rejection records a cancelled outcome; that keeps
     * `approvedMoves >= completedMoves + cancelledMoves` without ever double-counting.
     */
    private fun dispatchApproved(action: GameAction?): Boolean {
        val profile = allowedProfile
        if (action == null) {
            refreshOverlay("Move rejected: check game and session.")
            return false
        }
        if (profile == null || action !in profile.supportedActions || gestureInFlight ||
            foregroundPackage != profile.packageName ||
            session.state == SessionController.State.STOPPED ||
            session.state == SessionController.State.PAUSED
        ) {
            session.reportGestureCancelled()
            refreshOverlay("Move rejected: check game and session.")
            return false
        }
        val dm = resources.displayMetrics
        val region = if (profile.packageName == packageName) demoBoardRegion else null
        val originX = region?.left?.toFloat() ?: 0f
        val originY = region?.top?.toFloat() ?: 0f
        val width = region?.width()?.toFloat() ?: dm.widthPixels.toFloat()
        val height = region?.height()?.toFloat() ?: dm.heightPixels.toFloat()
        val extConfig = activeExternalConfig
        val computed = if (extConfig != null) {
            SwipePathCalculator.compute(action, extConfig, originX, originY, width, height)
        } else {
            val points = when (action) {
                GameAction.LEFT -> floatArrayOf(.72f, .55f, .28f, .55f)
                GameAction.RIGHT -> floatArrayOf(.28f, .55f, .72f, .55f)
                GameAction.UP -> floatArrayOf(.50f, .68f, .50f, .36f)
                GameAction.DOWN -> floatArrayOf(.50f, .36f, .50f, .68f)
            }
            ComputedSwipe(
                originX + points[0] * width,
                originY + points[1] * height,
                originX + points[2] * width,
                originY + points[3] * height,
                220L
            )
        }
        val path = Path().apply {
            moveTo(computed.startX, computed.startY)
            lineTo(computed.endX, computed.endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, computed.durationMs))
            .build()
        gestureInFlight = true
        val submitted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                gestureInFlight = false
                session.reportGestureCompleted()
                refreshOverlay("Swipe completed.")
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                gestureInFlight = false
                session.reportGestureCancelled()
                refreshOverlay("Swipe cancelled; retry with a new selection.")
            }
        }, null)
        if (!submitted) {
            gestureInFlight = false
            // Android refused the gesture outright, so no callback will ever arrive for it.
            session.reportGestureCancelled()
        }
        refreshOverlay(if (submitted) "Swipe submitted." else "Android rejected gesture.")
        return submitted
    }

    private fun removeOverlay() {
        val view = overlay
        if (view != null) runCatching { wm?.removeView(view) }
        overlay = null
        wm = null
        status = null
        actionLabel = null
    }
}
