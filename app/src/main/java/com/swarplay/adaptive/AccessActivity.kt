package com.swarplay.adaptive

import android.graphics.Color
import android.os.*
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import com.swarplay.game.SwarAccessibilityService
import com.swarplay.practice.dp
import kotlin.random.Random

/** Calibration never arms a game. The only outputs are labelled trials and approved settings. */
class AccessActivity : ComponentActivity() {
    private val store by lazy { AccessStore(this) }
    private val routes = AccessStore.touchRoutes
    private val main = Handler(Looper.getMainLooper())
    private lateinit var body: LinearLayout
    private val ink = Color.rgb(20,44,69)
    private val teal = Color.rgb(0,102,93)
    private var epoch = 0

    override fun onStart() {
        super.onStart()
        SwarAccessibilityService.active?.stopControls()
        dashboard()
    }

    override fun onStop() {
        epoch++
        main.removeCallbacksAndMessages(null)
        super.onStop()
    }

    private fun page(title: String) {
        epoch++
        main.removeCallbacksAndMessages(null)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20),dp(36),dp(20),dp(48))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.rgb(246,249,250)); addView(body) })
        text(title,26)
    }

    private fun text(s: String, size: Int = 17) = TextView(this).apply {
        text = s
        textSize = size.toFloat()
        setTextColor(ink)
        setPadding(0,dp(8),0,dp(8))
        body.addView(this)
    }

    private fun button(label: String, action: () -> Unit): Button {
        val revision = epoch
        return Button(this).apply {
            text = label
            isAllCaps = false
            minHeight = dp(56)
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(teal)
            setOnClickListener { if (revision == epoch && isAttachedToWindow) action() }
            body.addView(this)
        }
    }

    private fun AccessSetting.description() =
        if (route == Route.DIRECT) route.label else "${route.label} · $intervalMs ms per item"

    private fun dashboard(message: String = "") {
        page("Find a comfortable control")
        val history = store.history()
        val current = store.approved(routes)
        val best = AccessLearner.recommend(history,routes)
        text("Current · ${current?.description() ?: "Manual settings"}",19)
        if (message.isNotEmpty()) text(message)
        text("Try either control three times. No game opens and no swipes are sent. Pause or leave whenever you like.")
        routes.forEach { route -> button("Try ${route.label.lowercase()}") { intro(route) } }
        if (best != null) {
            text("Suggested · ${best.suggested!!.description()}",21)
            text("Comfort comes first. Among comfortable controls we favour fewer unintended presses, then fewer misses, then faster responses. Recent tests count more.")
        } else text("No recommendation yet. You can still play with touch.")
        for (route in routes) {
            val e = AccessLearner.estimate(route,history.getValue(route)) ?: continue
            text(route.label,21)
            text("${e.hits} of ${e.n} hits · ${e.unintended} unintended · ${e.n-e.hits-e.unintended} missed\nLast rating · ${e.effort.name.lowercase()}")
            if (e.suggested != null) {
                button("Review ${e.suggested.description()}") { review(e.suggested) }
            } else text(e.reason)
        }
        if (current != null) button("Return to manual settings") { store.disable(); dashboard() }
        button("Done") { finish() }
        if (history.values.any { it.isNotEmpty() }) {
            text("Only the last six tests per control and your approved setting stay on this device. Clear before changing players.")
            button("Clear control history and approval") { store.clear(); dashboard("Cleared.") }
        }
    }

    private fun intro(route: Route) {
        page(route.label)
        text(if (route == Route.DIRECT) "Wait for Go. Press the named button, then release."
            else "Wait until the star is highlighted. Press Select once and release. Holding freezes your choice.")
        text("There are three short trials. If the five-second window feels tiring, stop. The game stays available.")
        button("Start test") { trial(route,emptyList()) }
        button("Back") { dashboard() }
    }

    private fun trial(route: Route, previous: List<Trial>) {
        page("Trial ${previous.size+1} of 3")
        val revision = epoch
        val direct = route == Route.DIRECT
        val target = Random.nextInt(2)
        val status = text(if (direct) "Wait for Go…" else "○ Circle     ·     ☆ Star",22)
        val help = text(if (direct) "Wait for a button name" else "Wait for the star")
        val controls = (if (direct) listOf("Left","Right") else listOf("Select")).map { label ->
            button(label) {}.apply { minHeight = dp(72) }
        }
        button("Stop this test") { dashboard("Incomplete test discarded.") }
        val probe = Probe(route,target)
        fun complete(result: Trial) {
            if (revision != epoch) return
            val results = previous + result
            if (results.size == 3) {
                page("How did that feel?")
                text("${results.count { it.result == Result.HIT }} of 3 intended selections. Rate this control to save the test.")
                for (effort in Effort.entries) button(effort.name.lowercase().replaceFirstChar { it.uppercase() }) {
                    store.learn(route,Block(results,effort))
                    dashboard("Test saved. Your active control has not changed.")
                }
                button("Discard test") { dashboard() }
            } else {
                page(when (result.result) {
                    Result.HIT -> "Selected · ${result.responseMs} ms"
                    Result.EARLY -> "Pressed before the cue"
                    Result.WRONG -> "Different button selected"
                    Result.MISS -> "No selection recorded"
                })
                button("Next trial") { trial(route,results) }
                button("Discard test") { dashboard() }
            }
        }
        controls.forEachIndexed { index, b ->
            b.setOnTouchListener { _, event ->
                val p = probe
                if (revision != epoch) return@setOnTouchListener true
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        p.press(index,event.eventTime)
                        help.text = "Release to finish"
                    }
                    MotionEvent.ACTION_UP -> p.release()?.let(::complete)
                    MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> dashboard("Interrupted test discarded.")
                }
                true
            }
            b.setOnClickListener {
                val p = probe
                if (revision == epoch) {
                    p.press(index,SystemClock.uptimeMillis())
                    p.release()?.let(::complete)
                }
            }
        }
        val delay = Random.nextLong(850,2200)
        // Until the cue is shown, any press must count as early even on a busy UI thread.
        main.postDelayed({
            if (revision == epoch && !probe.held) {
                probe.show(SystemClock.uptimeMillis())
                status.text = if (direct) "Go · ${controls[target].text}" else "○ Circle     ·     ▶ ★ Star"
                status.setTextColor(teal)
                help.text = if (direct) "Press the named button" else "Press Select"
                status.announceForAccessibility(status.text)
                main.postDelayed({ if (revision == epoch) probe.timeout(SystemClock.uptimeMillis())?.let(::complete) },5050)
            }
        },delay)
    }

    private fun review(setting: AccessSetting) {
        page("Review your control")
        text(setting.description(),22)
        if (setting.route == Route.TOUCH) {
            text("The suggested pace includes extra time beyond your slowest hit in the latest test. Watch the highlight before deciding.")
            val line = text("▶ Apple     ·     Sun",22)
            val revision = epoch
            var first = true
            val tick = object : Runnable {
                override fun run() {
                    if (epoch != revision) return
                    first = !first
                    line.text = if (first) "▶ Apple     ·     Sun" else "Apple     ·     ▶ Sun"
                    main.postDelayed(this,setting.intervalMs)
                }
            }
            main.postDelayed(tick,setting.intervalMs)
            if (setting.intervalMs < 5000) button("Slow down by up to 500 ms") {
                review(setting.copy(intervalMs = minOf(5000,setting.intervalMs+500)))
            }
        }
        text("Applies to all four practice activities and Free Play. Advanced switch settings can use a separate input. Direct touch remains available. No practice limits will change.")
        button("Use this control") {
            if (store.approve(setting,routes)) dashboard("Saved for your next session.")
            else dashboard("Please test this control again.")
        }
        button("Keep current settings") { dashboard() }
    }
}
