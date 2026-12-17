package org.partituras.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Compact offline bank of RECORDED musical instrument samples. It is audio data,
 * independent of the written score and of the existing wavetable fallback.
 *
 * The decoder validates lengths before allocating, does not require Android,
 * and is called before AudioTrack starts. No I/O, allocation, or decoding is
 * performed in the real-time PCM loop.
 */
class SampledPcmBank private constructor(
    val sampleRate: Int,
    private val byPatch: Array<List<NoteSample>>
) {
    class NoteSample internal constructor(
        val patch: TimbrePatch,
        val rootMidi: Int,
        val referenceVelocity: Int,
        val loopStart: Int,
        val loopEnd: Int,
        private val data: ShortArray
    ) {
        val frameCount: Int get() = data.size
        val loopBlendFrames: Int = if (loopEnd > loopStart) minOf(320, (loopEnd - loopStart) / 5) else 0
        internal val loopResume: Int = loopStart + loopBlendFrames

        fun positionFor(elapsed: Double): Double {
            if (loopBlendFrames == 0) return elapsed.coerceAtMost(data.size.toDouble())
            if (elapsed < loopEnd) return elapsed
            return loopResume + (elapsed - loopEnd) % (loopEnd - loopResume)
        }

        /** Output -1..+1, with a second lookup ONLY in the last 320 loop frames. */
        fun read(position: Double): Double {
            val idx = position.toInt()
            if (idx < 0 || idx >= data.lastIndex) return 0.0
            val frac = position - idx
            val one = (data[idx] * (1.0 - frac) + data[idx + 1] * frac) / 32768.0
            if (loopBlendFrames == 0 || position < loopEnd - loopBlendFrames) return one
            val offset = position - (loopEnd - loopBlendFrames)
            if (offset >= loopBlendFrames || position >= loopEnd) return one
            val otherPos = loopStart + offset
            val otherIndex = otherPos.toInt()
            val otherFrac = otherPos - otherIndex
            val two = (data[otherIndex] * (1.0 - otherFrac) +
                data[otherIndex + 1] * otherFrac) / 32768.0
            val ratio = offset / loopBlendFrames
            return one * (1.0 - ratio) + two * ratio
        }
    }

    fun select(patch: TimbrePatch, midi: Int, velocity: Int): NoteSample? {
        val candidates = byPatch[patch.ordinal]
        if (candidates.isEmpty()) return null
        // Pitch is more important than velocity in sample selection. Two
        // recorded velocities keep the attack difference, not only the gain.
        val selected = candidates.minByOrNull {
            abs(it.rootMidi - midi) * 10 + abs(it.referenceVelocity - velocity) / 5
        }
        // Avoid chipmunk-like resampling at the ends of the MIDI range.
        // An extreme note transparently falls back to the old synthesizer.
        return selected?.takeIf { abs(it.rootMidi - midi) <= 18 }
    }

    companion object {
        private const val MAX_BANK_BYTES = 14 * 1024 * 1024
        private const val MAX_SAMPLES = 256
        private const val MAX_FRAMES = 100_000

        fun decode(bytes: ByteArray): SampledPcmBank {
            require(bytes.size in 20..MAX_BANK_BYTES) { "Sample bank length invalid" }
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(8).also { buffer.get(it) }
            require(magic.contentEquals("PENTSM01".toByteArray(Charsets.US_ASCII))) {
                "Sample bank magic invalid"
            }
            require(buffer.int == 1) { "Sample bank version unsupported" }
            val rate = buffer.int
            require(rate in 16_000..48_000) { "Sample bank rate invalid" }
            val count = buffer.int
            require(count in 1..MAX_SAMPLES) { "Sample count invalid" }
            val lists = Array(TimbrePatch.entries.size) { ArrayList<NoteSample>() }
            repeat(count) {
                require(buffer.remaining() >= 24) { "Truncated bank header" }
                val patch = buffer.int
                val root = buffer.int
                val velocity = buffer.int
                val loopStart = buffer.int
                val loopEnd = buffer.int
                val frames = buffer.int
                require(patch in TimbrePatch.entries.indices && root in 0..127 &&
                    velocity in 1..127 && frames in 512..MAX_FRAMES &&
                    frames.toLong() * 2 <= buffer.remaining()) { "Invalid sample metadata" }
                require((loopStart == 0 && loopEnd == 0) ||
                    (loopStart >= 0 && loopEnd in (loopStart + 650) until frames - 1)) {
                    "Invalid sample loop"
                }
                val pcm = ShortArray(frames)
                for (i in 0 until frames) pcm[i] = buffer.short
                lists[patch] += NoteSample(TimbrePatch.entries[patch], root, velocity,
                    loopStart, loopEnd, pcm)
            }
            require(!buffer.hasRemaining()) { "Unexpected sample bank trailing bytes" }
            return SampledPcmBank(rate, Array(lists.size) { lists[it].toList() })
        }
    }
}
