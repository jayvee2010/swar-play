package com.swarplay.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.swarplay.core.*
import com.swarplay.data.SessionSummaryStore
import com.swarplay.access.SingleSwitchScanner
import com.swarplay.access.SwitchSource
import com.swarplay.access.SwitchInputRouter

/**
 * Explicitly user-enabled cross-app input bridge. No autonomous gameplay:
 * the player selects a direction and explicitly confirms or skips a practice prompt.
 * Recognition is not connected in this milestone.
 */
class SwarAccessibilityService : AccessibilityService(), ExternalGameBridge {
    companion object {
        var active by mutableStateOf<SwarAccessibilityService?>(null)
            private set
    }

    private val launcher by lazy { PlayBubble(this) { enableBubble(false) } }
    var launcherEnabled by mutableStateOf(false)
        private set
    private var outsideApp = false
    private var receiverRegistered = false
    private val screenReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
            if (intent.action == android.content.Intent.ACTION_SCREEN_OFF) {
                outsideApp = false
                launcher.hide()
                stopControls()
            } else refreshBubble()
        }
    }
    fun enableBubble(enabled: Boolean) {
        launcherEnabled = enabled
        refreshBubble()
    }
    private fun refreshBubble() {
        if (!launcherEnabled || !outsideApp || allowedProfile != null || rope != null) launcher.hide()
        else launcher.show()
    }
    private fun disconnect() {
        enableBubble(false)
        if (receiverRegistered) {
            unregisterReceiver(screenReceiver)
            receiverRegistered = false
        }
        stopControls()
        if (active === this) active = null
    }

    val session = SessionController()
    private var rope: com.swarplay.practice.RopeBridge? = null

    @androidx.annotation.RequiresApi(30)
    fun beginRopes(setup: com.swarplay.practice.Setup) {
        stopControls()
        launcher.hide()
        rope = com.swarplay.practice.RopeBridge(this, setup) {
            rope = null
            refreshBubble()
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        launcher.hide()
        if (rope != null) stopControls()
        refreshBubble()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }
    private var allowedProfile: GameProfile? = null
    private var activeExternalConfig: ExternalGameProfile? = null
    private var foregroundPackage: String? = null
    private var gestureInFlight = false
    private var demoBoardRegion: Rect? = null
    private var scanner: SingleSwitchScanner? = null
    private val switchRouter = SwitchInputRouter()
    private var scanTitle: TextView? = null
    private var scanDetails: TextView? = null
    private var scanButton: Button? = null
    private val scanHandler = Handler(Looper.getMainLooper())
    private var sessionEpoch: Long = 0
    private val scanTicker = object : Runnable {
        override fun run() {
            val activeScanner = scanner ?: return
            if (foregroundPackage == allowedProfile?.packageName &&
                session.state != SessionController.State.STOPPED) {
                if (switchRouter.pressedSource == null && activeScanner.tick()) refreshScanner()
            }
            scanHandler.postDelayed(this, 100L)
        }
    }

    val isSingleSwitchEnabled: Boolean get() = scanner != null
    val chosenSwitchSource: SwitchSource get() = switchRouter.selectedSource

    /** For teammates: feed edges from one user-approved/calibrated source. */
    fun onSwitchDown(source: SwitchSource): Boolean {
        val activeScanner = scanner ?: return false
        if (source !in listOf(SwitchSource.TOUCH,SwitchSource.EXTERNAL_SWITCH) &&
            allowedProfile?.packageName != packageName) return false
        if (foregroundPackage != allowedProfile?.packageName ||
            session.state == SessionController.State.STOPPED || gestureInFlight) return false
        if (source == SwitchSource.TOUCH &&
            switchRouter.pressedSource != null &&
            switchRouter.pressedSource != SwitchSource.TOUCH) {
            // A deliberate on-screen backup can regain control even if a
            // detector incorrectly remains held. No gesture is dispatched.
            switchRouter.reset()
            activeScanner.release()
        }
        if (!switchRouter.press(source)) return false
        // Freeze the current highlight. A cancelled press never reaches the scanner.
        return true
    }

    fun onSwitchUp(source: SwitchSource) {
        if (!switchRouter.release(source)) return
        val current = scanner ?: return
        if (foregroundPackage != allowedProfile?.packageName || gestureInFlight ||
            session.state == SessionController.State.STOPPED) return
        val effect = current.press()
        current.release()
        if (effect != null) handleSwitchEffect(effect)
        refreshScanner()
    }

    /**
     * Optional tested keyboard/USB/Bluetooth switch path. Only consumes a
     * small allowlist of select keys, when this source is explicitly chosen
     * and the approved game is foreground. Otherwise keys pass through.
     */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (scanner == null || switchRouter.selectedSource != SwitchSource.EXTERNAL_SWITCH ||
            foregroundPackage != allowedProfile?.packageName) return false
        val supported = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            event.keyCode == KeyEvent.KEYCODE_ENTER ||
            event.keyCode == KeyEvent.KEYCODE_SPACE ||
            event.keyCode == KeyEvent.KEYCODE_BUTTON_A
        if (!supported) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                onSwitchDown(SwitchSource.EXTERNAL_SWITCH)
            }
            KeyEvent.ACTION_UP -> if (event.isCanceled) switchRouter.release(SwitchSource.EXTERNAL_SWITCH)
                else onSwitchUp(SwitchSource.EXTERNAL_SWITCH)
        }
        return true
    }

    /** For detectors that already enforce stable crossing and return-to-neutral. */
    fun onSwitchPulse(source: SwitchSource): Boolean {
        val triggered = onSwitchDown(source)
        if (triggered) onSwitchUp(source)
        return triggered
    }

    private fun refreshScanner() {
        val s = scanner ?: return
        val active = s.highlighted
        val statusText = when (s.page) {
            SingleSwitchScanner.Page.WAITING -> "Move sent to Android. No repeated activation."
            SingleSwitchScanner.Page.PRACTICE -> "Pending ${s.pendingDirection}: choose fallback, end practice, or STOP."
            SingleSwitchScanner.Page.PAUSED -> "PAUSED — scan Resume or STOP."
            SingleSwitchScanner.Page.CONFIRM -> "Confirm selected ${s.pendingDirection}, cancel, or STOP."
            else -> "Scan ${s.page.name.lowercase()} at ${s.intervalMillis} ms/item."
        }
        scanTitle?.text = active?.let { "▶ ${it.name.replace('_', ' ')}" }
            ?: when (s.page) {
                SingleSwitchScanner.Page.WAITING -> "WAITING FOR SWIPE"
                else -> s.page.name
            }
        scanDetails?.text = statusText + " Input: ${switchRouter.selectedSource.name}. Large button always works."
        scanButton?.isEnabled = s.page != SingleSwitchScanner.Page.WAITING &&
            s.page != SingleSwitchScanner.Page.STOPPED
    }

    private fun handleSwitchEffect(effect: SingleSwitchScanner.Effect) {
        val s = scanner ?: return
        when (effect) {
            is SingleSwitchScanner.Effect.SelectDirection,
            is SingleSwitchScanner.Effect.CommitDirection -> {
                val action = when (effect) {
                    is SingleSwitchScanner.Effect.SelectDirection -> effect.direction
                    is SingleSwitchScanner.Effect.CommitDirection -> effect.direction
                    else -> return
                }
                if (!gameIsReady()) {
                    s.dispatchFinished()
                    refreshOverlay("Game not foreground; no action issued.")
                } else if (session.state == SessionController.State.AWAITING_CUE &&
                    effect is SingleSwitchScanner.Effect.CommitDirection) {
                    if (session.pendingAction == action) {
                        dispatchApproved(session.skipAndMove())
                    } else {
                        s.dispatchFinished()
                    }
                } else if (session.choose(action)) {
                    if (session.state == SessionController.State.AWAITING_CUE) {
                        s.awaitPractice()
                        refreshOverlay("Practice pending: scan Play Move, Cancel, End Practice, Pause, Stop.")
                    } else {
                        dispatchApproved(session.accessibleMove())
                    }
                } else {
                    s.dispatchFinished()
                    refreshOverlay("Move unavailable during rest. Pause or end practice.")
                }
            }
            SingleSwitchScanner.Effect.CancelMove -> {
                session.cancelPending()
                refreshOverlay("Pending move cancelled; no swipe sent.")
            }
            SingleSwitchScanner.Effect.EndPractice -> {
                session.endPractice()
                refreshOverlay("Practice ended. Free Play remains active.")
            }
            SingleSwitchScanner.Effect.Pause -> {
                session.pause()
                refreshOverlay("Session paused.")
            }
            SingleSwitchScanner.Effect.Resume -> {
                session.resume()
                refreshOverlay("Session resumed.")
            }
            SingleSwitchScanner.Effect.Stop -> stopControls()
            SingleSwitchScanner.Effect.ChangeInput -> {
                val available = if (allowedProfile?.packageName == packageName)
                    listOf(SwitchSource.TOUCH,SwitchSource.EXTERNAL_SWITCH,SwitchSource.HEAD,SwitchSource.HUM)
                else listOf(SwitchSource.TOUCH,SwitchSource.EXTERNAL_SWITCH)
                val next = available[(available.indexOf(switchRouter.selectedSource) + 1) % available.size]
                switchRouter.select(next)
                refreshOverlay("Input changed to ${next.name}. Enable that detector separately; touch backup stays available.")
            }
            is SingleSwitchScanner.Effect.SpeedChanged ->
                refreshOverlay("Scan speed: ${effect.intervalMillis} ms/item.")
        }
        refreshScanner()
    }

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
        if (!receiverRegistered) {
            registerReceiver(screenReceiver,android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_SCREEN_OFF)
                addAction(android.content.Intent.ACTION_USER_PRESENT)
            })
            receiverRegistered = true
        }
    }

    fun begin(
        profile: GameProfile,
        mode: PlayMode,
        plan: RehabPlan?,
        enableSingleSwitch: Boolean = false,
        source: SwitchSource = SwitchSource.TOUCH,
        intervalMillis: Long = 1400,
        confirmSelections: Boolean = false,
        directionOrder: List<GameAction> = listOf(GameAction.LEFT, GameAction.UP, GameAction.RIGHT, GameAction.DOWN)
    ) {
        stopControls()
        sessionEpoch++
        launcher.hide()
        allowedProfile = profile
        activeExternalConfig = null
        demoBoardRegion = null
        switchRouter.select(source)
        scanner = if (enableSingleSwitch) SingleSwitchScanner(
            initialIntervalMillis = intervalMillis,
            confirmationEnabled = confirmSelections,
            allowPractice = mode == PlayMode.REHABILITATION,
            directionOrder = directionOrder
        ).also { it.start() } else null
        session.start(mode, plan)
        showOverlay()
        if (scanner != null) {
            scanHandler.removeCallbacks(scanTicker)
            scanHandler.post(scanTicker)
        }
        refreshOverlay("Select a move. The game must be foreground.")
    }

    /**
     * Universal entry point for ANY pre-existing external Android game
     * (2048 Open Fun Game, Candy Crush Saga, Subway Surfers, or custom packages).
     */
    fun beginExternalGame(config: ExternalGameProfile, mode: PlayMode, plan: RehabPlan?,
        settings: com.swarplay.access.SingleSwitchSettings) {
        begin(config.toCoreProfile(), mode, plan, settings.enabled, settings.source,
            settings.intervalMillis, settings.confirmation, settings.directionOrder())
        activeExternalConfig = config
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
        if (android.os.Build.VERSION.SDK_INT >= 30 && event != null) rope?.event(event)
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val next = event.packageName?.toString()
            if (next == packageName && event.className?.toString()?.startsWith(packageName) != true &&
                outsideApp && launcherEnabled && allowedProfile == null && rope == null) return
            outsideApp = next != null && next !in setOf(packageName,"android","com.android.systemui",
                "com.android.settings","com.android.permissioncontroller","com.google.android.permissioncontroller",
                "com.android.packageinstaller","com.google.android.packageinstaller")
            if (next != foregroundPackage && launcherEnabled && outsideApp) launcher.collapse()
            if (foregroundPackage != next) {
                switchRouter.reset()
                if (activeExternalConfig != null && foregroundPackage == allowedProfile?.packageName) {
                    stopControls()
                    return
                }
            }
            foregroundPackage = next
            refreshBubble()
        }
    }

    override fun onInterrupt() = stopControls()

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    fun stopControls() {
        if (android.os.Build.VERSION.SDK_INT >= 30) rope?.stop()
        rope = null
        sessionEpoch++
        scanHandler.removeCallbacks(scanTicker)
        scanner?.stop()
        scanner = null
        switchRouter.reset()
        gestureInFlight = false
        savePracticeSummary()
        session.stop()
        stopListener?.invoke()
        allowedProfile = null
        activeExternalConfig = null
        demoBoardRegion = null
        foregroundPackage = null
        removeOverlay()
        refreshBubble()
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
        if (scanner != null) {
            scanTitle = TextView(this).apply {
                text = "Scanning..."
                textSize = 24f
                setTextColor(0xFFFFFF80.toInt())
                panel.addView(this)
            }
            scanDetails = TextView(this).apply {
                textSize = 12f
                setTextColor(0xFFFFFFFF.toInt())
                panel.addView(this)
            }
            scanButton = controlButton("ACTIVATE / single switch") {
                if (switchRouter.pressedSource == SwitchSource.TOUCH) onSwitchUp(SwitchSource.TOUCH)
                else onSwitchPulse(SwitchSource.TOUCH)
            }.also {
                it.setOnTouchListener { view, event ->
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> onSwitchDown(SwitchSource.TOUCH)
                        android.view.MotionEvent.ACTION_UP -> if (switchRouter.pressedSource == SwitchSource.TOUCH) view.performClick()
                        android.view.MotionEvent.ACTION_CANCEL, android.view.MotionEvent.ACTION_POINTER_DOWN ->
                            switchRouter.release(SwitchSource.TOUCH)
                    }
                    true
                }
                it.textSize = 17f
                it.minHeight = (resources.displayMetrics.density * 56).toInt()
                panel.addView(it)
            }
            refreshScanner()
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
        if (scanner == null) panel.addView(directions)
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
        if (scanner == null) panel.addView(controls)
        val safety = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        safety.addView(controlButton("Pause / resume") {
            switchRouter.reset()
            if (session.state == SessionController.State.PAUSED) {
                session.resume()
                scanner?.start()
            } else {
                session.pause()
                scanner?.pauseExternally()
            }
            refreshScanner()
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
            gravity = (if (scanner != null) Gravity.BOTTOM else Gravity.TOP) or
                Gravity.CENTER_HORIZONTAL
            y = (resources.displayMetrics.density * 12).toInt()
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
            scanner?.dispatchFinished()
            refreshScanner()
            refreshOverlay("Move rejected: check game and session.")
            return false
        }
        if (profile == null || action !in profile.supportedActions || gestureInFlight ||
            foregroundPackage != profile.packageName ||
            session.state == SessionController.State.STOPPED ||
            session.state == SessionController.State.PAUSED
        ) {
            session.reportGestureCancelled()
            scanner?.dispatchFinished()
            refreshScanner()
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
        switchRouter.reset()
        scanner?.awaitingGestureOutcome()
        refreshScanner()
        gestureInFlight = true
        val dispatchEpoch = sessionEpoch
        val submitted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                if (sessionEpoch != dispatchEpoch) return
                gestureInFlight = false
                scanner?.dispatchFinished()
                refreshScanner()
                session.reportGestureCompleted()
                refreshOverlay("Swipe completed.")
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                if (sessionEpoch != dispatchEpoch) return
                gestureInFlight = false
                scanner?.dispatchFinished()
                refreshScanner()
                session.reportGestureCancelled()
                refreshOverlay("Swipe cancelled; retry with a new selection.")
            }
        }, null)
        if (!submitted) {
            gestureInFlight = false
            scanner?.dispatchFinished()
            refreshScanner()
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
        scanTitle = null
        scanDetails = null
        scanButton = null
    }
}
