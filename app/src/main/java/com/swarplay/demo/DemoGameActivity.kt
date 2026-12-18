package com.swarplay.demo

import android.Manifest
import androidx.activity.ComponentActivity
import com.swarplay.sensor.FaceCueCamera
import com.swarplay.sensor.FaceTurnDetector
import com.swarplay.access.SwitchSource
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.swarplay.core.GameAction
import com.swarplay.core.RecallExercise
import com.swarplay.core.Cue
import com.swarplay.core.SessionController
import com.swarplay.game.SwarAccessibilityService
import com.swarplay.sensor.VocalCueListener

/**
 * Real interactive local 2048-style test board. It accepts ordinary swipes,
 * including those Android dispatches from the AccessibilityService.
 * This is a diagnostic playground, NOT an existing third-party game.
 */
class DemoGameActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var sensorStatus: TextView
    private lateinit var board: DemoBoardView
    private var voiceListener: VocalCueListener? = null
    private var faceCamera: FaceCueCamera? = null
    private lateinit var cameraStatus: TextView
    private val permissionCode = 2401
    private val cameraPermissionCode = 2402
    private val recall = RecallExercise()
    private val uiHandler = Handler(Looper.getMainLooper())
    private lateinit var recallLabel: TextView
    private lateinit var recallAnswers: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 140, 24, 24)
            setBackgroundColor(Color.rgb(250, 248, 239))
        }
        val title = TextView(this).apply {
            text = "SwarPlay · Live control playground"
            textSize = 21f
            setTextColor(Color.rgb(90, 79, 67))
        }
        container.addView(title)
        status = TextView(this).apply {
            text = "Swipe the board manually, or use the SwarPlay overlay. Moves: 0"
            textSize = 15f
            setTextColor(Color.DKGRAY)
        }
        container.addView(status)
        board = DemoBoardView(this) { action, moves ->
            status.text = "Last swipe: ${action.name} · Received gestures: $moves"
        }
        container.addView(board, LinearLayout.LayoutParams(-1, (resources.displayMetrics.density * 310).toInt()))
        // Use the actual board bounds, not guessed screen-relative touch positions.
        fun updateBoardRegion() {
            val loc = IntArray(2)
            board.getLocationOnScreen(loc)
            if (board.width > 0 && board.height > 0)
                SwarAccessibilityService.active?.setDemoBoardRegion(
                    Rect(loc[0], loc[1], loc[0] + board.width, loc[1] + board.height)
                )
        }
        board.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateBoardRegion() }
        board.post { updateBoardRegion() }
        recallLabel = TextView(this).apply {
            text = "Cognitive recall (select Memory / recall in Rehabilitation Mode)."
            textSize = 15f
            setTextColor(Color.rgb(90, 79, 67))
        }
        container.addView(recallLabel)
        container.addView(Button(this).apply {
            text = "Start selected-direction recall"
            setOnClickListener {
                val session = SwarAccessibilityService.active?.session
                val action = session?.pendingAction
                if (session?.state != SessionController.State.AWAITING_CUE ||
                    session.activeExercise != Cue.RECALL || action == null) {
                    recallLabel.text = "Select a direction in the overlay during a cognitive practice session first."
                    recallAnswers.visibility = View.GONE
                } else {
                    recall.start(action)
                    recallAnswers.visibility = View.GONE
                    recallLabel.text = "Remember: ${action.name}. The direction will disappear shortly."
                    uiHandler.postDelayed({
                        if (!isFinishing && recall.isAnswerReady()) {
                            recallLabel.text = "Which direction did you select? Choose below."
                            recallAnswers.visibility = View.VISIBLE
                        }
                    }, 2700L)
                }
            }
        })
        recallAnswers = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        for (action in GameAction.entries) {
            recallAnswers.addView(Button(this).apply {
                text = action.name.take(1)
                setOnClickListener {
                    val correct = recall.answer(action)
                    recallAnswers.visibility = View.GONE
                    if (correct) {
                        val accepted = SwarAccessibilityService.active?.confirmRecall(action) ?: false
                        recallLabel.text = if (accepted) "Recall correct: move submitted."
                            else "Recall correct, but game/session was not ready. Try a new prompt."
                    } else {
                        recallLabel.text = "Different direction selected. You can restart recall or skip practice."
                    }
                }
            })
        }
        container.addView(recallAnswers)
        sensorStatus = TextView(this).apply {
            text = "Microphone test OFF. Tap Enable sound to test a sustained vocal tone."
            textSize = 13f
            setTextColor(Color.DKGRAY)
        }
        container.addView(sensorStatus)
        val voiceButton = Button(this).apply {
            text = "Enable sound cue (experimental)"
            setOnClickListener {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    startVoice()
                } else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), permissionCode)
            }
        }
        container.addView(voiceButton)
        cameraStatus = TextView(this).apply {
            text = "Camera test OFF. Use Enable head turns to drive left/right."
            textSize = 13f
            setTextColor(Color.DKGRAY)
        }
        container.addView(cameraStatus)
        container.addView(Button(this).apply {
            text = "Enable head turns (experimental)"
            setOnClickListener {
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                    startCamera()
                else requestPermissions(arrayOf(Manifest.permission.CAMERA), cameraPermissionCode)
            }
        })
        container.addView(Button(this).apply {
            text = "STOP camera"
            setOnClickListener {
                stopCamera()
                cameraStatus.text = "Camera stopped."
            }
        })
        container.addView(Button(this).apply {
            text = "STOP sound"
            setOnClickListener {
                stopVoice()
                sensorStatus.text = "Microphone stopped."
            }
        })
        container.addView(Button(this).apply {
            text = "Reset board"
            setOnClickListener {
                board.reset()
                status.text = "Board reset."
            }
        })
        container.addView(Button(this).apply {
            text = "End SwarPlay session"
            setOnClickListener {
                stopVoice()
                stopCamera()
                SwarAccessibilityService.active?.stopControls()
                finish()
            }
        })
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(container)
        }
        scroll.viewTreeObserver.addOnScrollChangedListener {
            board.post {
                val loc = IntArray(2)
                board.getLocationOnScreen(loc)
                if (board.width > 0 && board.height > 0)
                    SwarAccessibilityService.active?.setDemoBoardRegion(
                        Rect(loc[0], loc[1], loc[0] + board.width, loc[1] + board.height)
                    )
            }
        }
        setContentView(scroll)
        SwarAccessibilityService.active?.setDemoStopListener {
            stopCamera()
            stopVoice()
            cameraStatus.text = "Camera stopped."
            sensorStatus.text = "Microphone stopped."
        }
    }

    private fun startVoice() {
        stopVoice()
        sensorStatus.text = "Listening for sustained voiced sound. Not speech recognition."
        voiceListener = VocalCueListener(
            onStatus = { msg -> runOnUiThread { sensorStatus.text = msg } },
            onCue = {
                runOnUiThread {
                    val bridge = SwarAccessibilityService.active
                    val dispatched = if (bridge?.isSingleSwitchEnabled == true) {
                        bridge.onSwitchPulse(SwitchSource.HUM)
                    } else bridge?.confirmFromVocalCue() ?: false
                    sensorStatus.text = if (dispatched) {
                        if (bridge?.isSingleSwitchEnabled == true) "Humming switch accepted by scanner."
                        else "Vocal cue detected: action submitted."
                    } else "Humming detected; select HUM as the switch source or a direction first."
                }
            }
        ).also { it.start() }
    }

    private fun startCamera() {
        stopCamera()
        cameraStatus.text = "Starting front camera..."
        faceCamera = FaceCueCamera(
            activity = this,
            onTurn = { turn ->
                runOnUiThread {
                    val direction = if (turn == FaceTurnDetector.Turn.LEFT)
                        GameAction.LEFT else GameAction.RIGHT
                    val bridge = SwarAccessibilityService.active
                    val submitted = if (bridge?.isSingleSwitchEnabled == true) {
                        bridge.onSwitchPulse(SwitchSource.HEAD)
                    } else bridge?.moveFromHeadTurn(direction) ?: false
                    cameraStatus.text = if (submitted) {
                        if (bridge?.isSingleSwitchEnabled == true) "Head turn registered as one switch event."
                        else "Head turn detected: ${direction.name}. Move submitted."
                    } else "Head turn detected; choose HEAD as switch source or check game mode."
                }
            },
            onStatus = { msg -> runOnUiThread { cameraStatus.text = msg } }
        ).also { it.start() }
    }

    private fun stopCamera() {
        faceCamera?.close()
        faceCamera = null
    }

    private fun stopVoice() {
        voiceListener?.stop()
        voiceListener = null
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == permissionCode) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startVoice()
            else sensorStatus.text = "Microphone permission denied; manual controls remain available."
        } else if (requestCode == cameraPermissionCode) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startCamera()
            else cameraStatus.text = "Camera permission denied; manual controls remain available."
        }
    }

    override fun onPause() {
        recall.reset()
        uiHandler.removeCallbacksAndMessages(null)
        stopCamera()
        stopVoice()
        super.onPause()
    }

    override fun onDestroy() {
        SwarAccessibilityService.active?.setDemoStopListener(null)
        stopCamera()
        stopVoice()
        super.onDestroy()
    }
}

class DemoBoardView(
    context: android.content.Context,
    private val onMove: (GameAction, Int) -> Unit
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cells = intArrayOf(2,0,4,0, 0,4,4,0, 2,8,0,16, 0,0,0,2)
    private var moveCount = 0
    private var downX = 0f
    private var downY = 0f

    fun reset() {
        cells = intArrayOf(2,0,4,0, 0,4,4,0, 2,8,0,16, 0,0,0,2)
        moveCount = 0
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val boardSize = width.coerceAtMost(height).toFloat()
        val left = (width - boardSize) / 2
        val top = (height - boardSize) / 2
        paint.color = Color.rgb(187,173,160)
        canvas.drawRoundRect(left,top,left+boardSize,top+boardSize,14f,14f,paint)
        val gap = boardSize * .018f
        val tile = (boardSize - 5*gap)/4
        for (i in 0..15) {
            val value = cells[i]
            val x = left + gap + (i%4)*(tile+gap)
            val y = top + gap + (i/4)*(tile+gap)
            paint.color = when(value) {
                0 -> Color.rgb(205,193,180)
                2 -> Color.rgb(238,228,218)
                4 -> Color.rgb(237,224,200)
                8 -> Color.rgb(242,177,121)
                16 -> Color.rgb(245,149,99)
                else -> Color.rgb(246,124,95)
            }
            canvas.drawRoundRect(x,y,x+tile,y+tile,8f,8f,paint)
            if (value != 0) {
                paint.color = if (value < 8) Color.rgb(119,110,101) else Color.WHITE
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = tile*.41f
                paint.isFakeBoldText = true
                canvas.drawText(value.toString(), x+tile/2,y+tile/2-(paint.ascent()+paint.descent())/2,paint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x-downX
                val dy = event.y-downY
                if (maxOf(kotlin.math.abs(dx),kotlin.math.abs(dy)) < 45f) return true
                val action = if(kotlin.math.abs(dx)>kotlin.math.abs(dy)) {
                    if(dx<0) GameAction.LEFT else GameAction.RIGHT
                } else if(dy<0) GameAction.UP else GameAction.DOWN
                shift(action)
                moveCount++
                onMove(action,moveCount)
                invalidate()
                return true
            }
        }
        return true
    }

    private fun shift(direction: GameAction) {
        val next = cells.clone()
        for (line in 0..3) {
            val index = (0..3).map { j ->
                when(direction) {
                    GameAction.LEFT -> line*4+j
                    GameAction.RIGHT -> line*4+(3-j)
                    GameAction.UP -> j*4+line
                    GameAction.DOWN -> (3-j)*4+line
                }
            }
            val values = index.map { cells[it] }.filter { it != 0 }
            val merged = mutableListOf<Int>()
            var j=0
            while(j<values.size) {
                if(j+1<values.size && values[j]==values[j+1]) {
                    merged.add(values[j]*2)
                    j+=2
                } else {
                    merged.add(values[j])
                    j++
                }
            }
            index.forEachIndexed { k,idx -> next[idx] = merged.getOrElse(k){0} }
        }
        cells = next
    }
}
