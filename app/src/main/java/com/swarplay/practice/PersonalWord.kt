package com.swarplay.practice

import kotlin.math.*

typealias Speech = List<DoubleArray>

/** 16 kHz mono PCM. Frames last 25 ms with 10 ms hops. No recordings in the profile. */
object Cepstra {
    private val window = DoubleArray(400) { .54 - .46 * cos(2 * PI * it / 399) }
    private val edges = IntArray(28) {
        (512 * 700 * ((1 + 7800.0 / 700).pow(it / 27.0) - 1) / 16000).roundToInt()
    }
    private val dct = Array(13) { k -> DoubleArray(26) { cos(PI * k * (it + .5) / 26) } }

    private fun frame(pcm: ShortArray, start: Int): DoubleArray {
        val re = DoubleArray(512)
        val im = DoubleArray(512)
        for (i in window.indices) {
            val s = start + i
            re[Integer.reverse(i) ushr 23] = window[i] * (pcm[s] - .97 * pcm.getOrElse(s-1) { 0 })
        }
        var half = 1
        while (half < 512) {
            for (j in 0 until half) {
                val a = -PI * j / half
                val c = cos(a)
                val s = sin(a)
                for (i in j until 512 step 2 * half) {
                    val k = i + half
                    val x = c * re[k] - s * im[k]
                    val y = c * im[k] + s * re[k]
                    re[k] = re[i] - x
                    im[k] = im[i] - y
                    re[i] += x
                    im[i] += y
                }
            }
            half *= 2
        }
        val logEnergy = DoubleArray(26) { b ->
            val left = edges[b]
            val mid = edges[b+1]
            val right = edges[b+2]
            var energy = 0.0
            for (k in left until right) {
                val weight = if (k < mid) (k-left).toDouble()/(mid-left)
                    else (right-k).toDouble()/(right-mid)
                energy += weight * (re[k]*re[k] + im[k]*im[k])
            }
            ln(energy + 1e-6)
        }
        return DoubleArray(13) { k -> logEnergy.indices.sumOf { dct[k][it] * logEnergy[it] } }
    }

    fun rms(pcm: ShortArray) = sqrt(pcm.sumOf { it.toDouble()*it } / pcm.size.coerceAtLeast(1))

    fun extract(pcm: ShortArray, noise: Double): Speech? {
        if (pcm.size < 400 || pcm.any { abs(it.toInt()) >= 32760 }) return null
        val starts = (0..pcm.size-400 step 160).toList()
        val energy = starts.map { start ->
            sqrt((start until start+400).sumOf { pcm[it].toDouble()*pcm[it] } / 400)
        }
        val gate = maxOf(120.0, noise * 3, energy.max() * .075)
        val first = energy.indexOfFirst { it > gate }
        val last = energy.indexOfLast { it > gate }
        if (first < 0 || last-first < 12 || energy.count { it > gate } < 10 ||
            last == starts.lastIndex || last-first > 220) return null
        val frames = starts.subList(first, last+1).map { frame(pcm, it) }
        val mean = frames.map { it[0] }.average()
        frames.forEach { it[0] = (it[0]-mean) * .1 }
        return frames
    }
}

class PersonalWord private constructor(private val examples: List<Speech>, val threshold: Double) {
    fun matches(sample: Speech?) = sample != null && sample.isNotEmpty() &&
        examples.map { distance(it, sample) }.sorted()[1] <= threshold

    companion object {
        /** Dynamic time warping, normalised by the length of the winning alignment. */
        internal fun distance(a: Speech, b: Speech): Double {
            if (a.isEmpty() || b.isEmpty()) return Double.POSITIVE_INFINITY
            val cost = DoubleArray(b.size+1) { Double.POSITIVE_INFINITY }
            val length = IntArray(cost.size)
            cost[0] = 0.0
            for (x in a) {
                var diagonal = cost[0]
                var steps = 0
                cost[0] = Double.POSITIVE_INFINITY
                for (j in 1..b.size) {
                    val old = cost[j]
                    val oldLength = length[j]
                    var best = diagonal
                    var count = steps
                    if (old < best) { best = old; count = oldLength }
                    if (cost[j-1] < best) { best = cost[j-1]; count = length[j-1] }
                    val y = b[j-1]
                    cost[j] = best + sqrt(x.indices.sumOf { (x[it]-y[it]).pow(2) })
                    length[j] = count+1
                    diagonal = old
                    steps = oldLength
                }
            }
            return cost.last()/length.last()
        }

        fun train(samples: List<Speech>, negative: Speech): PersonalWord? {
            if (samples.size != 3 || samples.any { it.isEmpty() } || negative.isEmpty()) return null
            val worst = samples.indices.maxOf { i ->
                samples.indices.filter { it != i }.map { distance(samples[i], samples[it]) }.average()
            }
            val nearest = samples.minOf { distance(it, negative) }
            if (!nearest.isFinite() || nearest <= worst * 1.1) return null
            return PersonalWord(samples.toList(), (worst + nearest) / 2)
        }
    }
}
