package org.partituras.core

import java.io.File

fun main() {
    val path = File("app/src/main/assets/soundbank/pentario-samples-v1.psb")
    val startLoad = System.nanoTime()
    val bank = SampledPcmBank.decode(path.readBytes())
    val loadMs = (System.nanoTime() - startLoad) / 1e6
    val programs = listOf(0,9,19,24,33,40,42,56,57,65,71,73,80)
    val notes = (0 until 48).map { i ->
        ScheduledNote(48 + i % 36, 0.0, 3.2, "id$i", 1, programs[i % programs.size], 100)
    }
    val plan = PlaybackPlan(notes, emptyList(), 3.2)
    fun synth(useSamples: Boolean): Double {
        val measured = ArrayList<Double>()
        repeat(13) { t ->
            val s = ScorePcmSynth(plan, sampledBank = if (useSamples) bank else null)
            val pcm = ShortArray(1024)
            val start = System.nanoTime()
            while (s.endSample > 0) {
                // fixed number of frames: 3.2 seconds; last chunk may overrun
                break
            }
            var rendered = 0L
            while (rendered < s.endSample) {
                val c = minOf(pcm.size.toLong(),s.endSample-rendered).toInt()
                s.render(pcm,c)
                rendered += c
            }
            val end = System.nanoTime()
            if (t >= 3) measured += (end-start)/1e6
        }
        return measured.sorted()[measured.size/2]
    }
    // Alternate modes to counter JVM warmup and OS scheduling bias.
    val first = synth(true)
    val second = synth(false)
    val third = synth(false)
    val fourth = synth(true)
    println("Sound bank parsed in %.2f ms; recorded %.2f/%.2f ms; synthetic %.2f/%.2f ms for 3.2 s, 48 voices".format(loadMs,first,fourth,second,third))
}
