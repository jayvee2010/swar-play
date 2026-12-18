package com.swarplay.sensor

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import kotlin.concurrent.thread
import kotlin.math.sqrt

/** On-device demo vocal-tone detector. Does not identify language, word or speaker. */
class VocalCueListener(
    private val onStatus: (String) -> Unit,
    private val onCue: () -> Unit
) {
    @Volatile private var running = false
    private var recorder: AudioRecord? = null
    private var worker: Thread? = null

    @SuppressLint("MissingPermission") // Permission is checked by caller.
    fun start() {
        if (running) return
        val rate = 16000
        val minSize = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minSize <= 0) {
            onStatus("Audio input not supported.")
            return
        }
        val audio = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                rate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minSize,4096)
            )
        } catch (e: Exception) {
            onStatus("Unable to start microphone: ${e.javaClass.simpleName}")
            return
        }
        if(audio.state != AudioRecord.STATE_INITIALIZED) {
            audio.release()
            onStatus("Microphone unavailable.")
            return
        }
        recorder = audio
        running = true
        worker = thread(name="SwarPlay-Vocal-Cue", isDaemon=true) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            try {
                audio.startRecording()
                val buffer = ShortArray(2048)
                var positiveFrames = 0
                var silentFrames = 0
                var armed = true
                var lastCueAt = 0L
                while(running) {
                    val n = audio.read(buffer,0,buffer.size)
                    if(n<=0) continue
                    val tone = ToneDetector.isVoicedTone(buffer,n)
                    if(tone) {
                        positiveFrames++
                        silentFrames=0
                    } else {
                        positiveFrames=0
                        silentFrames++
                    }
                    if(silentFrames>=4) armed=true
                    if(positiveFrames>=6 && armed && System.currentTimeMillis()-lastCueAt>1400) {
                        armed=false
                        lastCueAt=System.currentTimeMillis()
                        onCue()
                    }
                }
            } catch(e: Exception) {
                if(running) onStatus("Audio capture stopped: ${e.javaClass.simpleName}")
            } finally {
                runCatching { audio.stop() }
                audio.release()
                if(recorder === audio) recorder = null
            }
        }
    }

    fun stop() {
        running=false
        runCatching { recorder?.stop() }
        worker?.interrupt()
        worker=null
    }
}

/** Autocorrelation and energy test for sustained periodic audio (experimental). */
object ToneDetector {
    fun isVoicedTone(input: ShortArray, size: Int, sampleRate: Int=16000): Boolean {
        if(size < 640 || sampleRate <= 0) return false
        val n = minOf(size,2048)
        var total=0.0
        var mean=0.0
        for(i in 0 until n) mean += input[i]
        mean /= n
        for(i in 0 until n) {
            val d = input[i]-mean
            total += d*d
        }
        val rms=sqrt(total/n)
        if(rms < 650.0) return false
        val minLag=sampleRate/450
        val maxLag=minOf(sampleRate/90,n/2)
        var best=0.0
        for(lag in minLag..maxLag step 2) {
            var corr=0.0
            var energyA=0.0
            var energyB=0.0
            for(i in 0 until n-lag step 2) {
                val a=input[i]-mean
                val b=input[i+lag]-mean
                corr+=a*b
                energyA+=a*a
                energyB+=b*b
            }
            if(energyA>0 && energyB>0) {
                val score=corr/sqrt(energyA*energyB)
                if(score>best) best=score
            }
        }
        return best >= .73
    }
}
