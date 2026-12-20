package com.swarplay.practice

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.*
import android.graphics.*
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.*
import com.swarplay.core.Cue
import kotlin.math.*

const val GAME = "com.zeptolab.ctr.ads"

data class Setup(val choices: List<Choice>, val cue: Cue?, val hi: Boolean, val scanMs: Long,
                 val teach: Choice? = null, val voice: VoiceProfile? = null,
                 val word: Word = Word.SCISSORS, val clues: CluePack = CluePack.builtin)

fun Context.newTurn(setup: Setup): PracticeTurn {
    val prefs = getSharedPreferences("lastPracticeTurn", Context.MODE_PRIVATE)
    val session = java.util.UUID.randomUUID().toString()
    return PracticeTurn(setup.choices,setup.cue) { r, status ->
        val key = if (r.cue == null) "free" else "sample"
        prefs.edit().putString(key, "$session · ${r.move} · ${r.cue ?: "Free Play"} · ${r.evidence} · " +
            "hints=${r.hints} mismatch=${r.mismatch} unclear=${r.unclear} · $status").commit()
    }
}

/** A separate gesture adapter inside the existing service, mutually exclusive with direction mode. */
@androidx.annotation.RequiresApi(30)
class RopeBridge(private val service: AccessibilityService, private var setup: Setup, private val onClosed: () -> Unit) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val storage = service.getSharedPreferences("verifiedRopes",Context.MODE_PRIVATE)
    private val paths = mutableMapOf<String,Stroke>()
    private var overlay: View? = null
    private var panel: PracticePanel? = null
    private var active = true
    private var foreground = false
    private var window = -1
    private val gameActivity = service.packageManager.getLaunchIntentForPackage(GAME)?.component?.className.orEmpty()
    private var busy = false
    private var profile = ""
    private lateinit var area: Rect
    private var strip = 0
    private val timeout = Runnable { stop() }
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = stop()
    }

    init {
        service.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        main.postDelayed(timeout, 20000)
    }

    private fun geometry(): String {
        val metrics = wm.currentWindowMetrics
        val b = metrics.bounds
        val i = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val version = service.packageManager.getPackageInfo(GAME,0).longVersionCode
        return "$GAME/$version/${b.flattenToString()}/$i/${service.resources.configuration.orientation}/${service.resources.displayMetrics.densityDpi}/${setup.choices.size}"
    }
    private fun valid() = active && foreground &&
        service.getSystemService(PowerManager::class.java).isInteractive &&
        !service.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked &&
        runCatching { geometry() == profile }.getOrDefault(false)

    fun event(e: AccessibilityEvent) {
        if (!active || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        android.util.Log.d("SwarRope", "Window package=${e.packageName} class=${e.className} id=${e.windowId} display=${if (Build.VERSION.SDK_INT >= 33) e.displayId else 0} foreground=$foreground")
        // Accessibility overlays emit their own widget events; they are not app switches.
        if (overlay?.isAttachedToWindow == true && e.packageName?.toString() == service.packageName &&
            e.className?.toString()?.startsWith("android.widget.") == true) return
        val defaultDisplay = if (Build.VERSION.SDK_INT >= 33) e.displayId == Display.DEFAULT_DISPLAY
            else service.getSystemService(android.hardware.display.DisplayManager::class.java)
                .displays.singleOrNull()?.displayId == Display.DEFAULT_DISPLAY
        if (!defaultDisplay || !RopeWindowPolicy.isGame(e.packageName?.toString(),
                e.className?.toString(), 0, gameActivity)) {
            if (foreground) stop()
            return
        }
        if (foreground) {
            if (!RopeWindowPolicy.sameWindow(window, e.windowId) || !valid()) stop()
            return
        }
        foreground = true
        window = e.windowId
        main.removeCallbacks(timeout)
        runCatching {
            profile = geometry()
            val m = wm.currentWindowMetrics
            val inset = m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val b = m.bounds
            strip = (b.height()*.42f).toInt()
            val pad = service.dp(12)
            area = Rect(inset.left+pad, inset.top+pad,b.width()-inset.right-pad,b.height()-strip-inset.bottom-pad)
            require(area.width() > pad && area.height() > pad && b.left == 0 && b.top == 0)
            setup.teach?.let { teach(it) } ?: play()
        }.onFailure { fail("Could not prepare the overlay. Check the display and game.") }
    }

    private fun fail(message: String) {
        android.util.Log.w("SwarRope", message)
        Toast.makeText(service,message,Toast.LENGTH_LONG).show()
        stop()
    }
    private fun replace(view: View, full: Boolean = false) {
        overlay?.let { wm.removeViewImmediate(it) }
        val params = WindowManager.LayoutParams(-1, if (full) -1 else strip,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.BOTTOM
                setFitInsetsTypes(0)
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        val safe = wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        if (!full) view.setPadding(view.paddingLeft + safe.left,view.paddingTop,
            view.paddingRight + safe.right,view.paddingBottom + safe.bottom)
        wm.addView(view,params)
        overlay = view
    }

    private fun teach(choice: Choice) {
        var pending: Stroke? = null
        val host = FrameLayout(service)
        val instructions = TextView(service).apply {
            setTextColor(Color.WHITE)
            text = "Trace across ${choice.label} inside the box. Touches intercepted."
            textSize = 17f
        }
        val canvas = object : View(service) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.CYAN
                strokeWidth = 5f
                style = Paint.Style.STROKE
            }
            var start: PointF? = null
            override fun onDraw(c: Canvas) {
                val offset = IntArray(2)
                getLocationOnScreen(offset)
                c.translate(-offset[0].toFloat(),-offset[1].toFloat())
                c.drawRect(area,paint)
                pending?.let { c.drawLine(px(it.x),py(it.y),px(it.endX),py(it.endY),paint) }
            }
            override fun onTouchEvent(e: MotionEvent): Boolean {
                val x = (e.rawX-area.left)/area.width()
                val y = (e.rawY-area.top)/area.height()
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { pending = null; start = PointF(x,y) }
                    MotionEvent.ACTION_UP -> {
                        pending = start?.let { Stroke(it.x,it.y,x,y) }?.takeIf { it.safe() }
                        start = null
                        instructions.text = if (pending == null) "Trace a longer line inside the box."
                            else "Review the line. Redraw or finish teaching."
                    }
                    MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> { start = null; pending = null }
                }
                invalidate()
                return true
            }
        }
        host.addView(canvas)
        val controls = column()
        controls.addView(instructions)
        controls.button("Finish teaching") {
            val stroke = pending ?: return@button
            val test = column()
            test.button("Opening matches · Test ${choice.label} once") {
                if (!busy && overlay === test) {
                    test.getChildAt(0).isEnabled = false
                    paths[choice.id] = stroke
                    dispatch(choice.id) { result ->
                        val review = column()
                        review.addView(TextView(service).apply { text = result; setTextColor(Color.WHITE) })
                        if (result == "Android completed · check rope") {
                            review.button("Only the intended rope broke · Save") {
                                if (valid()) {
                                    val value = listOf(stroke.x,stroke.y,stroke.endX,stroke.endY).joinToString(",")
                                    val ok = storage.edit().putString("$profile/${choice.id}",value).commit()
                                    fail(if (ok) "Path saved. Reset manually before playing." else "Could not save.")
                                } else stop()
                            }
                        }
                        review.button("Miss / wrong rope / unsure · discard") { stop() }
                        replace(review)
                    }
                }
            }
            test.button("Cancel") { stop() }
            replace(test)
        }
        controls.button("Cancel") { stop() }
        host.addView(controls,FrameLayout.LayoutParams(-1,strip,Gravity.BOTTOM))
        replace(host,true)
    }

    private fun column() = LinearLayout(service).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(0xff152438.toInt())
    }
    private fun LinearLayout.button(label: String, click: () -> Unit) {
        addView(Button(service).apply { text = label; setOnClickListener { if (active) click() } })
    }

    private fun play() {
        for (choice in setup.choices) {
            val raw = storage.getString("$profile/${choice.id}",null)
                ?: return fail("Teach and verify ${choice.label} first.")
            val p = raw.split(",").map { it.toFloat() }
            paths[choice.id] = Stroke(p[0],p[1],p[2],p[3]).also { require(it.safe()) }
        }
        val view = PracticePanel(service,service.newTurn(setup),setup.voice,setup.hi,setup.scanMs,
            ::dispatch, ::valid, ::stop, setup.word, setup.clues)
        setup = setup.copy(voice = null)
        panel = view
        replace(view)
    }
    private fun px(x: Float) = area.left + area.width()*x
    private fun py(y: Float) = area.top + area.height()*y

    private fun dispatch(id: String, done: (String) -> Unit) {
        if (busy || !valid()) return stop()
        val stroke = paths[id] ?: return stop()
        val origin = IntArray(2)
        val view = overlay ?: return stop()
        view.getLocationOnScreen(origin)
        if (!view.isAttachedToWindow || !stroke.safe() || origin[1] <= area.bottom) return stop()
        val path = Path().apply {
            moveTo(px(stroke.x),py(stroke.y))
            lineTo(px(stroke.endX),py(stroke.endY))
        }
        val gesture = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,180)).build()
        busy = true
        var completed = false
        fun finish(message: String) {
            if (!active || completed) return
            completed = true
            busy = false
            if (valid()) done(message) else stop()
        }
        main.postDelayed({ finish("Unknown · reset manually") },2000)
        val sent = runCatching {
            service.dispatchGesture(gesture,object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(g: GestureDescription?) = finish("Android completed · check rope")
                override fun onCancelled(g: GestureDescription?) = finish("Cancelled · reset manually")
            },main)
        }.getOrDefault(false)
        if (!sent) finish("Rejected · reset manually")
    }

    fun stop() {
        if (!active) return
        active = false
        service.unregisterReceiver(screenOff)
        main.removeCallbacksAndMessages(null)
        panel?.dispose()
        panel = null
        setup = setup.copy(voice = null)
        WordService.current?.close()
        overlay?.let { runCatching { wm.removeViewImmediate(it) } }
        overlay = null
        onClosed()
    }
}
