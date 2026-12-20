package com.swarplay.practice

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.*
import android.provider.Settings
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.swarplay.core.Cue
import com.swarplay.adaptive.AccessStore
import com.swarplay.adaptive.AccessActivity
import com.swarplay.game.SwarAccessibilityService

class PracticeActivity : ComponentActivity() {
    private val kind by lazy {
        com.swarplay.adaptive.ActivityKind.entries.firstOrNull { it.name == intent.getStringExtra("activityKind") }
            ?: com.swarplay.adaptive.ActivityKind.WORDS
    }
    private var word = Word.SCISSORS
    private val savedClues by lazy { getSharedPreferences("reviewedClues",MODE_PRIVATE) }
    private var download: ClueDownload? = null
    private fun pack() = savedClues.getString("pack",null)?.let(CluePack::parse) ?: CluePack.builtin
    private var pair = false
    private var hi = true
    private var speed = 0L
    private val recorder = VoiceWindow()
    private val samples = mutableListOf<Speech>()
    private var noise: Double? = null
    private var profile: VoiceProfile? = null
    private var preview: PracticePanel? = null
    private lateinit var list: LinearLayout
    private var visible = false
    private var transferred = false
    private val main = Handler(Looper.getMainLooper())
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        home(if (canRecord()) "Microphone enabled. Start with room noise." else "Microphone unavailable. Manual mode is ready.")
    }
    private fun canRecord() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
        (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        pair = getSharedPreferences("ropeLayout", MODE_PRIVATE).getBoolean("pair",false)
        SwarAccessibilityService.active?.stopControls()
    }
    override fun onStart() {
        super.onStart()
        speed = AccessStore(this).plan(kind).scanMs
        visible = true
        transferred = false
        home()
    }
    override fun onStop() {
        cancelDownload()
        visible = false
        main.removeCallbacksAndMessages(null)
        preview?.dispose()
        preview = null
        forget()
        if (!transferred) WordService.current?.close()
        super.onStop()
    }
    private fun forget() {
        recorder.cancel()
        profile = null
        noise = null
        samples.clear()
    }
    private fun page(title: String) {
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18),dp(32),dp(18),dp(44))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.rgb(245,249,250)); addView(list) })
        heading(title)
    }
    private fun heading(s: String) {
        list.addView(TextView(this).apply {
            text = s
            textSize = 22f
            setTypeface(typeface,android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(20,44,69))
            setPadding(0,dp(16),0,dp(8))
        })
    }
    private fun note(s: String) {
        list.addView(TextView(this).apply {
            text = s
            textSize = 17f
            setTextColor(Color.rgb(43,65,84))
            setPadding(0,dp(5),0,dp(10))
        })
    }
    private fun button(s: String, run: () -> Unit) {
        list.addView(Button(this).apply {
            text = s
            isAllCaps = false
            minHeight = dp(54)
            val primary = s.startsWith("Play ·") || s.startsWith("Open accessibility") || s == "Ready"
            setTextColor(if (primary) Color.WHITE else Color.rgb(13,69,67))
            textSize = 16f
            gravity = android.view.Gravity.CENTER
            setPadding(dp(12),dp(10),dp(12),dp(10))
            val shape = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (primary) Color.rgb(0,104,90) else Color.rgb(219,240,235))
                cornerRadius = dp(15).toFloat()
            }
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33358b81),shape,null)
            layoutParams = LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(8) }
            setOnClickListener { if (isAttachedToWindow) run() }
        })
    }
    private fun cancelDownload() {
        val previous = download
        download = null
        if (previous != null) kotlin.concurrent.thread { previous.cancel() }
    }

    private fun requestClues() {
        page("Household clues")
        note("Getting the shared pack. Your recordings and selected word stay on this device.")
        button("Cancel") { cancelDownload(); home() }
        val request = ClueDownload()
        download = request
        kotlin.concurrent.thread {
            val raw = request.fetch(com.swarplay.BuildConfig.CLUE_ORIGIN)
            val candidate = raw?.let(CluePack::parse)
            main.post {
                if (download !== request || !visible) return@post
                download = null
                if (candidate == null) {
                    home("No usable pack received. Your current clues are still available.")
                    return@post
                }
                page("Review both clues")
                note(if (candidate.source == "generated") "Generated preview" else "Cached AI preview")
                for (item in Word.entries) {
                    heading("${item.en} · ${item.hi}")
                    note(candidate.hint(item,false))
                    note(candidate.hint(item,true))
                }
                button("Approve and save offline") {
                    savedClues.edit().putString("pack",raw).apply()
                    home("Saved both clues for offline use.")
                }
                button("Keep current clues") { home() }
            }
        }
    }

    private fun home(status: String = "") {
        page(kind.title + " · Cut the Rope")
        if (status.isNotBlank()) note(status)
        val game = packageManager.getLaunchIntentForPackage(GAME)
        val live = Build.VERSION.SDK_INT >= 30 && game != null && SwarAccessibilityService.active != null
        note(if (kind.task == null) "Play without practice. Each cut needs a fresh scene check."
            else "One sample prompt, then Free Play. You can skip or stop at any time.")
        val choices = if (pair) RopeOpening.pair else RopeOpening.single
        button(if (pair) "Two ropes · switch to one" else "One rope · switch to two") {
            pair = !pair
            getSharedPreferences("ropeLayout",MODE_PRIVATE).edit().putBoolean("pair",pair).apply()
            home()
        }
        if (live) {
            note("Check the level before each cut. Teach the selected rope paths first.")
            button("Play · ${kind.title}") { launch(Setup(choices,kind.task,hi,speed),false) }
            if (kind.task != null) button("Play · Free Play") { launch(Setup(choices,null,hi,speed),false) }
            for (choice in choices) {
                button("Teach and test · ${choice.label}") { launch(Setup(choices,null,hi,0,choice),false) }
            }
            note("Reset the level manually between tests. Stop on menus or ads.")
        } else {
            if (Build.VERSION.SDK_INT < 30) note("Android 11 or newer is needed for live cuts.")
            else {
                if (game == null) {
                    note("Install the original game and finish its tutorial. You can still preview this activity below.")
                    button("Find Cut the Rope on Google Play") {
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                            "https://play.google.com/store/apps/details?id=$GAME"))) }
                            .onFailure { home("Search Google Play for Cut the Rope by ZeptoLab.") }
                    }
                }
                if (SwarAccessibilityService.active == null) {
                    note("Enable SwarPlay in Accessibility to display the controls and send a taught swipe.")
                    button("Open accessibility settings") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                }
            }
        }
        heading("Controls")
        if (kind.task == Cue.WORD) button(if (hi) "हिन्दी clues → English" else "English clues → हिन्दी") { hi = !hi; forget(); home() }
        button("Find my control · test and save a pace") {
            startActivity(Intent(this,AccessActivity::class.java))
        }
        button("Scan · ${if (speed == 0L) "off" else "$speed ms"} · change") {
            speed = when(speed) { 0L -> 1500; 1500L -> 2500; 2500L -> 4000; else -> 0 }
            home()
        }
        if (speed > 0) note("Hold Select to freeze the highlight. Release to choose.")
        if (kind.task == Cue.WORD) {
            heading("Picture and clues")
            button("Target · ${if (hi) word.hi else word.en} · change") {
                forget()
                word = if (word == Word.SCISSORS) Word.BOOK else Word.SCISSORS
                home()
            }
            note(if (pack().source == "builtin") "Built-in clues" else "Saved AI pack · reviewed")
            if (com.swarplay.BuildConfig.CLUE_ORIGIN.isNotEmpty()) {
                note("Downloads a shared Hindi and English pack. No audio or profile data sent.")
                button("Get AI clues for review") { requestClues() }
            } else note("Offline build · online packs are not configured.")
            if (savedClues.contains("pack")) button("Delete pack and use built-in clues") {
                savedClues.edit().clear().apply()
                home()
            }
            note(if (profile == null) "Words · manual confirmation available" else "Personal voice examples ready for one turn")
        }
        val modes = listOf(null to "Free Play", Cue.WORD to "Words", Cue.RECALL to
            if (pair) "Picture recall" else "Object recognition").filter { it.first == kind.task || it.first == null }
        heading("Try without swiping")
        for ((cue,label) in modes) button("Preview · $label") { launch(Setup(choices,cue,hi,speed),true) }
        if (kind.task == Cue.WORD) {
        heading("Personal word · optional")
        note("Use a quiet room. Mute game audio before setup. Audio stays in memory only. Similarity always needs your confirmation. Stop if tired or uncomfortable.")
        button("Set up microphone") {
            if (!canRecord()) permissions.launch(if (Build.VERSION.SDK_INT >= 33)
                arrayOf(Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS)
                else arrayOf(Manifest.permission.RECORD_AUDIO))
            else { forget(); enrol() }
        }
        }
        val saved = getSharedPreferences("lastPracticeTurn", MODE_PRIVATE)
        heading("Last local events")
        for (key in listOf("sample","free")) saved.getString(key,null)?.let { note(it.substringAfter(" · ")) }
        button("Back to games") { finish() }
        button("Clear results, voice examples and game paths") {
            android.app.AlertDialog.Builder(this)
                .setTitle("Clear saved rope paths and results?")
                .setMessage("You will need to teach your rope paths again.")
                .setNegativeButton("Keep",null)
                .setPositiveButton("Clear") { _,_ -> clearGameData() }.show()
        }
    }

    private fun clearGameData() {
            val saved = getSharedPreferences("lastPracticeTurn", MODE_PRIVATE)
            saved.edit().clear().apply()
            getSharedPreferences("ropeLayout", MODE_PRIVATE).edit().clear().apply()
            pair = false
            getSharedPreferences("verifiedRopes",MODE_PRIVATE).edit().clear().apply()
            forget()
            home("Cleared.")
    }

    private fun enrol(status: String = "") {
        page("Personal sound · ${if (hi) word.hi else word.en}")
        if (status.isNotBlank()) note(status)
        val label = when {
            noise == null -> "Stay quiet for one second"
            samples.size < 3 -> "Say the word once · example ${samples.size+1} of 3"
            else -> "Say a different word once"
        }
        note("Voluntary setup only. Skip if tiring. Match quality depends on your examples and the room.")
        button(label) {
            page("Listening…")
            note(label)
            button("Stop") { forget(); home() }
            recorder.capture(noise) { level, speech ->
                when {
                    level < 0 -> { forget(); home("Microphone unavailable. Use manual confirmation.") }
                    noise == null -> { noise = level; enrol() }
                    speech == null -> enrol("No clear example. You can use manual confirmation.")
                    samples.size < 3 -> { samples.add(speech); enrol() }
                    else -> {
                        val model = PersonalWord.train(samples,speech)
                        profile = model?.let { VoiceProfile(noise!!,it) }
                        samples.clear()
                        home(if (model == null) "Examples overlap. Use manual confirmation." else "Examples separated. Test with an unrelated sound in preview.")
                    }
                }
            }
        }
        button("Skip · use manual confirmation") { forget(); home() }
    }

    private fun launch(base: Setup, rehearsal: Boolean) {
        val config = base.copy(word = word, clues = pack(), voice = profile.takeIf { base.cue == Cue.WORD && canRecord() })
        if (!rehearsal && (Build.VERSION.SDK_INT < 30 || SwarAccessibilityService.active == null ||
                packageManager.getLaunchIntentForPackage(GAME) == null)) {
            home("Check Android 11+, the installed original game and SwarPlay accessibility permission.")
            return
        }
        fun open() {
            if (!visible) return
            if (rehearsal) {
                // Rehearsals never use the game adapter or write the live activity log.
                val turn = PracticeTurn(config.choices,config.cue) { _,_ -> true }
                val view = PracticePanel(this,turn,config.voice,config.hi,config.scanMs,
                    { _,done -> done("Preview only · no swipe") }, { true },
                    { preview = null; home() },config.word,config.clues)
                preview = view
                val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                layout.addView(TextView(this).apply {
                    text = "Preview only · no game input"
                    textSize = 18f
                    setPadding(dp(12),dp(24),dp(12),dp(12))
                })
                layout.addView(view,LinearLayout.LayoutParams(-1,0,1f))
                setContentView(layout)
            } else if (Build.VERSION.SDK_INT >= 30) {
                runCatching {
                    val service = requireNotNull(SwarAccessibilityService.active)
                    service.beginRopes(config)
                    transferred = true
                    startActivity(requireNotNull(packageManager.getLaunchIntentForPackage(GAME)))
                }.onFailure {
                    transferred = false
                    SwarAccessibilityService.active?.stopControls()
                    WordService.current?.close()
                    home("Could not start the game.")
                }
            }
        }
        if (config.voice == null) { open(); return }
        page("Preparing microphone…")
        val started = runCatching {
            startForegroundService(Intent(this, WordService::class.java).setAction("prepare"))
        }.isSuccess
        val deadline = SystemClock.elapsedRealtime()+3000
        fun waitForService() {
            if (!visible) return
            if (WordService.current != null) open()
            else if (started && SystemClock.elapsedRealtime() < deadline) main.postDelayed({ waitForService() },100)
            else { forget(); stopService(Intent(this,WordService::class.java)); home("Microphone unavailable. Manual confirmation ready.") }
        }
        waitForService()
    }
}
