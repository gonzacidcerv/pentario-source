package org.partituras.core
import kotlin.system.measureNanoTime

fun main() {
    val notes = (0 until 48).map { i ->
       ScheduledNote(40 + i % 36, 0.0, 3.0, "n$i", 1, (i % 11) * 8, 90)
    }
    val score = PlaybackPlan(notes, emptyList(), 3.2)
    val buffer = ShortArray(1024)
    fun runOnce(): Long {
        val synth = ScorePcmSynth(score)
        return measureNanoTime {
            var frames = 0L
            while (frames + buffer.size <= synth.endSample) {
                synth.render(buffer)
                frames += buffer.size
            }
        }
    }
    repeat(4) { runOnce() }
    val samples = List(12) { runOnce() }.sorted()
    println("Median render 48 voices / 3.2 s audio: " + (samples[samples.size/2]/1e6) + " ms")
    println("RAM tabulated lazily: up to 14 patches * 8 tables * 2049 float bytes (approx 900 KiB)")
}
