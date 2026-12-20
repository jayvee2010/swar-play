package com.swarplay.game

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import android.view.*
import android.widget.*
import com.swarplay.MainActivity
import com.swarplay.R
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Launcher only. It never teaches a path, starts a sensor, or injects gestures. */
internal class PlayBubble(
    private val service: AccessibilityService,
    private val disable: () -> Unit
) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val slop = ViewConfiguration.get(service).scaledTouchSlop
    private var attached: View? = null
    private var position = BubblePosition(Int.MAX_VALUE, dp(172))
    private var menuOpen = false
    private fun dp(value: Int) = (service.resources.displayMetrics.density * value).roundToInt()
    private fun unlocked() = !service.getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
        service.getSystemService(PowerManager::class.java).isInteractive

    private fun bounds(): Pair<Int,Int> {
        val dm = service.resources.displayMetrics
        if (Build.VERSION.SDK_INT < 30) return dm.widthPixels to dm.heightPixels
        val m = wm.currentWindowMetrics
        val i = m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        return m.bounds.width()-i.left-i.right to m.bounds.height()-i.top-i.bottom
    }

    private fun params(width: Int, height: Int) = WindowManager.LayoutParams(
        width,height,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "SwarPlay launcher"
    }

    fun hide() {
        val old = attached
        attached = null
        menuOpen = false
        if (old != null) runCatching { wm.removeViewImmediate(old) }
    }

    private fun mount(view: View, layout: WindowManager.LayoutParams, menu: Boolean) {
        hide()
        if (!unlocked()) return
        runCatching {
            wm.addView(view,layout)
            attached = view
            menuOpen = menu
        }.onFailure {
            disable()
            Toast.makeText(service,"Could not show the bubble. Reconnect SwarPlay in Accessibility.",Toast.LENGTH_LONG).show()
        }
    }

    fun show(force: Boolean = false) {
        if (!unlocked()) return hide()
        if (attached != null && !force) return
        val (width,height) = bounds()
        val size = dp(60)
        val layout = params(size,size)
        position = position.fit(width,height,size,true)
        layout.x = position.x
        layout.y = position.y
        val handle = ImageButton(service).apply {
            contentDescription = "Open SwarPlay. Drag to move."
            setImageResource(R.drawable.ic_swarplay)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(3),dp(3),dp(3),dp(3))
            setOnClickListener { if (attached === this) menu() }
        }
        var start = position
        var downX = 0f
        var downY = 0f
        var dragging = false
        handle.setOnTouchListener { view, e ->
            if (attached !== view) return@setOnTouchListener true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    start = position
                    downX = e.rawX; downY = e.rawY
                    dragging = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> dragging = true
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    val dx = (e.rawX-downX).roundToInt()
                    val dy = (e.rawY-downY).roundToInt()
                    if (abs(dx) > slop || abs(dy) > slop) dragging = true
                    if (dragging) {
                        position = BubblePosition(start.x+dx,start.y+dy).fit(width,height,size,e.actionMasked == MotionEvent.ACTION_UP)
                        layout.x = position.x
                        layout.y = position.y
                        runCatching { wm.updateViewLayout(view,layout) }.onFailure { hide() }
                    } else if (e.actionMasked == MotionEvent.ACTION_UP) view.performClick()
                }
                MotionEvent.ACTION_CANCEL -> dragging = true
            }
            true
        }
        mount(handle,layout,false)
    }

    fun collapse() { if (menuOpen) show(true) }

    private fun launch(intent: Intent) {
        hide()
        if (!unlocked()) return
        runCatching {
            service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }.onFailure {
            Toast.makeText(service,"Open SwarPlay from the app launcher.",Toast.LENGTH_LONG).show()
            show()
        }
    }

    private fun menu() {
        val (width,height) = bounds()
        val w = min(width,dp(304))
        val h = min(height,dp(498))
        val layout = params(w,h).apply {
            x = if (position.x == 0) 0 else width-w
            y = (position.y-h/2).coerceIn(0,height-h)
        }
        val scroll = ScrollView(service).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(Color.rgb(14,39,56))
            }
        }
        val column = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12),dp(10),dp(12),dp(10))
        }
        scroll.addView(column)
        fun item(label: String, action: () -> Unit) {
            column.addView(Button(service).apply {
                text = label
                isAllCaps = false
                textSize = 16f
                minHeight = dp(50)
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(dp(14),dp(8),dp(14),dp(8))
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(Color.rgb(31,64,82))
                    cornerRadius = dp(12).toFloat()
                }
                setOnClickListener { if (attached === scroll) action() }
            }, LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(5) })
        }
        item("SwarPlay   ·   Close ×") { collapse() }
        item("Hide bubble") { disable() }
        for (route in PlayRoute.entries) {
            item("${route.game}  ·  ${route.kind.title}") { launch(route.intent(service)) }
        }
        item("Open SwarPlay home") { launch(Intent(service, MainActivity::class.java)) }
        mount(scroll,layout,true)
    }
}
