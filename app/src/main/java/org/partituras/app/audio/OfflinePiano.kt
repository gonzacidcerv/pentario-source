package org.partituras.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import org.partituras.core.PlaybackPlan
import org.partituras.core.ScheduledNote
import org.partituras.core.ScorePcmSynth
import org.partituras.core.SampledPcmBank
import org.partituras.core.PlaybackProgressGate
import kotlin.math.max
import kotlin.math.min

/**
 * Offline playback with short PCM blocks and bounded polyphony. Actual waveform
 * synthesis runs through the pure Kotlin wavetable engine, without expensive
 * sine/exp calculations for every sounding note at every sample.
 */
class OfflinePiano(private val sampledAsset: (() -> ByteArray)? = null) {
    // Load/decode only once on an IO worker, before AudioTrack starts.
    // Any missing/corrupt resource leaves the existing wavetable fallback.
    private val soundBank: SampledPcmBank? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        runCatching { sampledAsset?.invoke()?.let(SampledPcmBank::decode) }.getOrNull()
    }
    @Volatile var useRecordedSounds: Boolean = true
    private val sampleRate = 22_050
    private val chunkSize = 1024
    // Only one AudioTrack session at a time: fast repeated auditions and a
    // subsequent score playback must never overlap on the same device.
    // Cancellation while waiting for this lock is immediate and consumes no
    // audio hardware buffers.
    private val audioSession = Mutex()
    @Volatile var outputGain: Float = 1f
        set(value) { field = value.coerceIn(0f, 1f) }

    suspend fun preview(midi: Int, gmProgramZeroBased: Int = 0) {
        play(PlaybackPlan(listOf(ScheduledNote(midi, 0.0, 0.32, "preview", 1, gmProgramZeroBased)),
            emptyList(), 0.34)) { }
    }

    suspend fun play(plan: PlaybackPlan, startSeconds: Double = 0.0,
                     onProgress: suspend (Double) -> Unit) {
        audioSession.lock()
        try {
            streamExclusive(plan, startSeconds, onProgress)
        } finally {
            audioSession.unlock()
        }
    }

    private suspend fun streamExclusive(plan: PlaybackPlan, startSeconds: Double,
                                        onProgress: suspend (Double) -> Unit) {
        val bank = if (useRecordedSounds) withContext(Dispatchers.IO) { soundBank } else null
        val synth = ScorePcmSynth(plan, sampleRate, bank)
        val channelMask = AudioFormat.CHANNEL_OUT_MONO
        val minBytes = AudioTrack.getMinBufferSize(sampleRate, channelMask, AudioFormat.ENCODING_PCM_16BIT)
        require(minBytes > 0) { "No se ha podido abrir el dispositivo de audio" }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(channelMask).build())
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(max(minBytes, chunkSize * 6))
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            error("AudioTrack no inicializado")
        }
        val begin = startSeconds.coerceIn(0.0, plan.totalSeconds)
        val startFrame = (begin * sampleRate).toLong()
        val lastFrame = synth.endSample
        val framesToPlay = lastFrame - startFrame
        val buffer = ShortArray(chunkSize)
        var cursor = startFrame
        // Progress throttling avoids frequent IO -> Main round trips while mixing.
        val progressGate = PlaybackProgressGate(sampleRate, initialFrame = startFrame)
        synth.seek(startFrame)
        // Resuming in the middle of a held note otherwise begins at an arbitrary
        // non-zero PCM sample. A tiny one-time fade-in avoids a speaker click;
        // the zero-start path and all subsequent audio blocks are unchanged.
        val seekFadeFrames = (sampleRate * 0.005).toInt().coerceAtLeast(1)
        var seekFadePosition = if (startFrame > 0L) 0 else seekFadeFrames

        fun audioProgress(): Double = (begin +
            track.playbackHeadPosition.toLong().coerceAtLeast(0L) / sampleRate.toDouble())
            .coerceIn(begin, plan.totalSeconds)

        suspend fun writeBlock(): Boolean {
            currentCoroutineContext().ensureActive()
            if (cursor >= lastFrame) return false
            val count = min(chunkSize.toLong(), lastFrame - cursor).toInt()
            synth.render(buffer, count, outputGain)
            if (seekFadePosition < seekFadeFrames) {
                var i = 0
                while (i < count && seekFadePosition < seekFadeFrames) {
                    // First sample is silent, then linearly reaches full gain.
                    buffer[i] = (buffer[i].toInt() *
                        (seekFadePosition.toDouble() / (seekFadeFrames - 1).coerceAtLeast(1)))
                        .toInt().toShort()
                    seekFadePosition++
                    i++
                }
            }
            var written = 0
            while (written < count) {
                currentCoroutineContext().ensureActive()
                val n = track.write(buffer, written, count - written, AudioTrack.WRITE_BLOCKING)
                check(n > 0) { "Error de salida de audio: $n" }
                written += n
            }
            cursor += count
            return true
        }

        try {
            // Prebuffer two short blocks before starting hardware playback.
            // This avoids start-up underruns without allocating entire compositions.
            writeBlock()
            writeBlock()
            track.play()
            while (writeBlock()) {
                if (progressGate.shouldPublish(cursor)) onProgress(audioProgress())
            }
            // AudioTrack can still have PCM queued after the last write.
            var checks = 0
            while (track.playbackHeadPosition.toLong() < framesToPlay && checks++ < 250) {
                currentCoroutineContext().ensureActive()
                if (checks % 4 == 0) onProgress(audioProgress())
                delay(10)
            }
            onProgress(plan.totalSeconds)
        } finally {
            try { track.pause(); track.flush(); track.release() } catch (_: Exception) { }
        }
    }
}
