package com.swarplay.practice

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.media.*
import android.os.*
import com.swarplay.game.SwarAccessibilityService
import kotlin.concurrent.thread

/** One bounded recording at a time. Cancelling invalidates both pending reads and results. */
class VoiceWindow {
    @Volatile private var epoch = 0L
    private val main = Handler(Looper.getMainLooper())
    fun cancel() { epoch++ }

    @SuppressLint("MissingPermission")
    fun capture(noise: Double?, done: (Double, Speech?) -> Unit) {
        val token = ++epoch
        thread(name = "PersonalWord") {
            val data = ShortArray(if (noise == null) 16000 else 48000)
            val result = try {
                val source = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(16000, AudioRecord.getMinBufferSize(
                        16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)))
                try {
                    source.startRecording()
                    val until = SystemClock.elapsedRealtime() + 4200
                    var n = 0
                    while (n < data.size && token == epoch && SystemClock.elapsedRealtime() < until) {
                        val read = source.read(data, n, minOf(1600, data.size-n), AudioRecord.READ_NON_BLOCKING)
                        check(read >= 0)
                        n += read
                        if (read == 0) Thread.sleep(10)
                    }
                    check(n == data.size && token == epoch)
                } finally { source.release() }
                Cepstra.rms(data) to noise?.let { Cepstra.extract(data, it) }
            } catch (_: Exception) {
                -1.0 to null
            } finally { data.fill(0) }
            main.post { if (epoch == token) done(result.first, result.second) }
        }
    }
}

data class VoiceProfile(val noise: Double, val model: PersonalWord)

/** Started only from visible setup after enrolment. No background microphone restart. */
class WordService : Service() {
    companion object {
        var current: WordService? = null
            private set
    }
    val window = VoiceWindow()
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != "prepare" ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            SwarAccessibilityService.active?.stopControls()
            stopSelf()
            return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("words", "Word practice", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, WordService::class.java).setAction("stop"),
            PendingIntent.FLAG_IMMUTABLE)
        try {
            startForeground(304, Notification.Builder(this, "words")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("SwarPlay · Word practice")
                .setContentText("Microphone available only during Ready")
                .setOngoing(true).addAction(Notification.Action.Builder(null, "Stop", stop).build()).build())
            current = this
        } catch (_: RuntimeException) { stopSelf() }
        return START_NOT_STICKY
    }
    fun close() {
        window.cancel()
        current = null
        stopSelf()
    }
    override fun onDestroy() {
        window.cancel()
        if (current === this) {
            current = null
            SwarAccessibilityService.active?.stopControls()
        }
        super.onDestroy()
    }
}
