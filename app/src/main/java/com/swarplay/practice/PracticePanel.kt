package com.swarplay.practice

import android.content.Context
import android.graphics.*
import android.os.*
import android.view.*
import android.widget.*
import com.swarplay.core.Cue

private class Picture(context: Context, private val icon: Symbol?, private val word: Word = Word.SCISSORS) : View(context) {
    init { contentDescription = icon?.name?.lowercase() ?: "Object to name" }
    override fun onDraw(canvas: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = 6f }
        val scale = minOf(width, height)/100f
        canvas.translate((width-scale*100)/2, (height-scale*100)/2)
        canvas.scale(scale, scale)
        with(canvas) {
            when (icon) {
                Symbol.APPLE -> {
                    p.color = Color.rgb(173,224,121)
                    drawOval(50f,3f,78f,20f,p)
                    drawLine(48f,11f,51f,36f,p)
                    p.color = Color.rgb(255,108,108)
                    drawOval(10f,25f,60f,92f,p)
                    drawOval(40f,25f,90f,92f,p)
                    p.color = Color.WHITE
                    drawCircle(29f,43f,5f,p)
                }
                Symbol.SUN -> {
                    p.color = Color.rgb(255,200,62)
                    drawCircle(50f,50f,25f,p)
                    repeat(8) { drawLine(50f,14f,50f,6f,p); rotate(45f,50f,50f) }
                }
                null -> if (word == Word.BOOK) {
                    p.color = Color.rgb(93,212,195)
                    drawRoundRect(4f,19f,96f,88f,5f,5f,p)
                    p.color = Color.WHITE
                    drawRoundRect(9f,12f,48f,80f,4f,4f,p)
                    drawRoundRect(52f,12f,91f,80f,4f,4f,p)
                    p.color = Color.rgb(45,92,112)
                    p.strokeWidth = 3f
                    for (y in listOf(30f,42f,54f,66f)) {
                        drawLine(17f,y,39f,y,p)
                        drawLine(60f,y,82f,y,p)
                    }
                } else {
                    p.style = Paint.Style.STROKE
                    p.color = Color.WHITE
                    drawLine(14f,8f,65f,66f,p)
                    drawLine(86f,8f,35f,66f,p)
                    p.color = Color.rgb(82,222,198)
                    drawCircle(25f,76f,14f,p)
                    drawCircle(75f,76f,14f,p)
                    drawPoint(50f,49f,p)
                }
            }
        }
    }
}

internal fun Context.dp(n: Int) = (n*resources.displayMetrics.density).toInt()
private const val INK = 0xff152438.toInt()

/** Same controls for the in-app rehearsal and the service. No direct gesture API here. */
class PracticePanel(
    context: Context, val turn: PracticeTurn, private var voice: VoiceProfile?,
    private val hi: Boolean, private var scanMs: Long,
    private val send: (String, (String) -> Unit) -> Unit,
    private val ready: () -> Boolean,
    private val close: () -> Unit,
    private val word: Word,
    private val pack: CluePack
) : LinearLayout(context) {
    private val main = Handler(Looper.getMainLooper())
    private val body = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll = ScrollView(context).apply { addView(body) }
    private val footer = LinearLayout(context)
    private val targets = mutableListOf<Button>()
    private var outcome = ""
    private var index = 0
    private var held: Button? = null
    private var generation = 0
    private var paused = false
    private val tick = object : Runnable {
        override fun run() {
            if (targets.isEmpty()) return
            if (held == null) {
                targets[index].setBackgroundColor(Color.LTGRAY)
                targets[index].setCompoundDrawablesWithIntrinsicBounds(0,0,0,0)
                index = (index+1)%targets.size
                highlight()
            }
            main.postDelayed(this, scanMs)
        }
    }
    private fun highlight() {
        targets[index].apply {
            setBackgroundColor(Color.rgb(113,235,205))
            requestRectangleOnScreen(Rect(0,0,width,height), true)
            setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.ic_media_play,0,0,0)
        }
    }
    /** Shared switch edge entry point. A release alone can never select a new screen. */
    fun switchEdge(down: Boolean) {
        if (down) {
            if (held == null) held = targets.getOrNull(index)
        } else {
            val item = held
            held = null
            item?.performClick()
        }
    }
    init {
        orientation = VERTICAL
        setPadding(context.dp(8),context.dp(4),context.dp(8),context.dp(4))
        setBackgroundColor(INK)
        addView(scroll, LayoutParams(-1,0,1f))
        addView(footer)
        render()
    }

    private fun line(s: String) {
        body.addView(TextView(context).apply { text = s; textSize = 18f; setTextColor(Color.WHITE) })
    }
    private fun control(label: String, row: LinearLayout = body, action: () -> Unit) {
        val gen = generation
        val button = Button(context).apply {
            text = label
            isAllCaps = false
            minHeight = context.dp(48)
            setTextColor(INK)
            setBackgroundColor(Color.LTGRAY)
            setOnClickListener {
                if (gen == generation && isAttachedToWindow) {
                    action()
                    if (gen == generation) render()
                }
            }
        }
        targets.add(button)
        row.addView(button, LayoutParams(if (row === body) -1 else 0,-2,if (row === body) 0f else 1f)
            .apply { setMargins(3,3,3,3) })
    }
    private fun legend() {
        line(if (turn.choices.size == 1) "Object recognition · Remember this picture" else "Remember the pair")
        for (choice in turn.choices) {
            val row = LinearLayout(context).apply { gravity = Gravity.CENTER }
            row.addView(Picture(context,choice.symbol),context.dp(60),context.dp(60))
            row.addView(TextView(context).apply {
                text = "  ${choice.symbol.name.lowercase()}  ·  ${choice.label}"
                textSize = 18f
                setTextColor(Color.WHITE)
            })
            body.addView(row)
        }
    }
    private fun words() {
        body.addView(Picture(context,null,word),-1,context.dp(88))
        val r = turn.record!!
        val clues = if (hi) listOf("इसका नाम बताइए", pack.hint(word,true), word.initialHi, word.hi)
            else listOf("Name this object", pack.hint(word,false), word.initialEn, word.en)
        line(clues[r.hints])
        if (r.unclear) line("I couldn’t tell. Your move is still ready.")
        else if (voice != null && WordService.current != null) {
            control("Ready · Listen for 3 seconds") {
                turn.listen()
                val token = turn.revision
                val profile = voice!!
                WordService.current?.window?.capture(profile.noise) { _, sample ->
                    if (token == turn.revision && isAttachedToWindow) {
                        turn.result(token, profile.model.matches(sample))
                        releaseMic()
                        render()
                    }
                }
            }
        } else line("Manual confirmation · microphone off")
        if (r.hints < 3) control(listOf("Meaning hint", "First sound", "Show word")[r.hints]) { turn.hint() }
        control("I tried it") { turn.tried(); releaseMic() }
    }

    private fun render() {
        generation++
        val gen = generation
        main.removeCallbacksAndMessages(null)
        body.removeAllViews()
        footer.removeAllViews()
        targets.clear()
        held = null
        index = 0
        val token = turn.revision
        val label = turn.selected?.label
        if (paused) {
            line("Paused · controls for this session only")
            if (scanMs > 0) {
                line("One-button scan · $scanMs ms")
                if (scanMs < 5000) control("Slow down to ${minOf(5000,scanMs+500)} ms") {
                    scanMs = minOf(5000,scanMs+500)
                }
                control("Switch to direct touch") { scanMs = 0 }
            } else control("Enable one-button scan · 2000 ms") { scanMs = 2000 }
            control("Resume · check scene again") { paused = false }
        }
        else {
            if (label != null) line("$label ready")
            when (turn.stage) {
                Stage.CHECK, Stage.RESET -> {
                    if (outcome.isNotBlank()) line(outcome)
                    if (turn.remaining == Cue.RECALL) legend()
                    line(if (turn.remaining == null) "Free Play · reset and check alignment" else "Sample · one prompt")
                    control("Scene matches · arm once") { turn.arm() }
                }
                Stage.SELECT -> turn.choices.forEach { choice ->
                    control(choice.label) { turn.choose(choice.id) }
                }
                Stage.WORD -> words()
                Stage.LISTENING -> {
                    line("Listening…")
                    body.addView(Picture(context,null,word),-1,context.dp(72))
                    main.postDelayed({
                        if (token == turn.revision) { turn.result(token,false); releaseMic(); render() }
                    },5000)
                }
                Stage.LEARN -> {
                    legend()
                    main.postDelayed({ if (turn.revision == token) { turn.hideLegend(token); render() } },1500)
                }
                Stage.ANSWER -> {
                    line(if (turn.choices.size == 1) "Which picture did you see?" else "Which picture means $label?")
                    val icons = LinearLayout(context)
                    val buttons = LinearLayout(context)
                    body.addView(icons)
                    body.addView(buttons)
                    Symbol.entries.forEach { s ->
                        icons.addView(Picture(context,s), LayoutParams(0,context.dp(64),1f))
                        control(s.name.lowercase(), buttons) { turn.answer(s) }
                    }
                    control("Show hint") { turn.hint() }
                }
                Stage.REVIEW -> {
                    line("Different picture. $label is still ready.")
                    control("Show the pair again") { turn.hint() }
                }
                Stage.CONFIRM -> {
                    line(when (turn.record!!.evidence) {
                        Evidence.SIMILAR -> "Similar to your example"
                        Evidence.SELF_REPORTED -> "Self-reported attempt"
                        Evidence.RECALLED -> "Picture matched"
                        Evidence.SKIPPED -> "Practice skipped"
                        else -> "Free Play"
                    })
                    control("Confirm cut · $label") {
                        val id = turn.take(token,ready()) ?: return@control
                        val flight = turn.revision
                        render()
                        send(id) { result ->
                            if (flight == turn.revision) {
                                turn.finish(flight,result)
                                outcome = result
                                render()
                            }
                        }
                    }
                }
                Stage.SENDING -> line("Sending once…")
                Stage.STOPPED -> {
                    releaseMic()
                    line("Session stopped. Check alignment and local storage.")
                }
            }
            if (turn.stage in setOf(Stage.LEARN,Stage.REVIEW,Stage.WORD,Stage.LISTENING,Stage.ANSWER))
                control("Skip practice · review cut") { turn.skip(); releaseMic() }
            if (turn.stage !in setOf(Stage.SENDING,Stage.STOPPED)) {
                if (label != null) control("Cancel cut") { turn.endPractice(); releaseMic() }
                if (turn.remaining != null || turn.record?.cue != null)
                    control("End practice · Free Play") { turn.endPractice(); releaseMic() }
                control("Pause · change control") {
                    if (label != null) { turn.endPractice(); releaseMic() }
                    else turn.disarmSelection()
                    paused = true
                }
            }
        }
        if (scanMs > 0 && turn.stage !in setOf(Stage.SENDING,Stage.LISTENING,Stage.LEARN)) {
            footer.addView(Button(context).apply {
                text = "Select"
                setOnClickListener {
                    if (gen == generation && held == null) { switchEdge(true); switchEdge(false) }
                }
                setOnTouchListener { _, e ->
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> switchEdge(true)
                        MotionEvent.ACTION_UP -> switchEdge(false)
                        MotionEvent.ACTION_CANCEL -> held = null
                    }
                    true
                }
            }, LayoutParams(0,-2,1f))
        }
        control("Stop",footer) { dispose(); close() }
        main.post {
            if (gen == generation) {
                scroll.scrollTo(0,0)
                if (scanMs > 0 && footer.childCount > 1) { highlight(); main.postDelayed(tick,scanMs) }
            }
        }
    }
    private fun releaseMic() {
        voice = null
        WordService.current?.close()
    }
    fun dispose() {
        generation++
        main.removeCallbacksAndMessages(null)
        turn.stop()
        releaseMic()
    }
}
