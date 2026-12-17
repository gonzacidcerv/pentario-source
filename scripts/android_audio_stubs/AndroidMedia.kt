package android.media

import java.util.concurrent.atomic.AtomicInteger

class AudioAttributes {
    class Builder {
        fun setUsage(usage: Int) = this
        fun setContentType(type: Int) = this
        fun build() = AudioAttributes()
    }
    companion object {
        const val USAGE_MEDIA = 1
        const val CONTENT_TYPE_MUSIC = 2
    }
}

class AudioFormat {
    class Builder {
        fun setEncoding(encoding: Int) = this
        fun setSampleRate(sampleRate: Int) = this
        fun setChannelMask(channel: Int) = this
        fun build() = AudioFormat()
    }
    companion object {
        const val CHANNEL_OUT_MONO = 4
        const val ENCODING_PCM_16BIT = 2
    }
}

/** JVM-only track stub. Asserts that only one hardware session can be live. */
class AudioTrack {
    companion object {
        const val MODE_STREAM = 1
        const val WRITE_BLOCKING = 0
        const val STATE_INITIALIZED = 1
        val active = AtomicInteger(0)
        val maxActive = AtomicInteger(0)
        val totalStarted = AtomicInteger(0)
        fun getMinBufferSize(rate: Int, mask: Int, encoding: Int) = 2_048
    }
    val state: Int = STATE_INITIALIZED
    private var released = false
    private var frames = 0
    val playbackHeadPosition: Int get() = frames
    init {
        val current = active.incrementAndGet()
        maxActive.updateAndGet { maxOf(current, it) }
    }
    class Builder {
        fun setAudioAttributes(attributes: AudioAttributes) = this
        fun setAudioFormat(format: AudioFormat) = this
        fun setTransferMode(mode: Int) = this
        fun setBufferSizeInBytes(bytes: Int) = this
        fun build() = AudioTrack()
    }
    fun play() { check(!released); totalStarted.incrementAndGet() }
    fun write(data: ShortArray, offset: Int, count: Int, mode: Int): Int {
        check(!released && count in 0..data.size - offset)
        Thread.sleep(2) // Enforce interleaving between audition requests.
        frames += count
        return count
    }
    fun pause() { check(!released) }
    fun flush() { check(!released) }
    fun release() {
        if (!released) {
            released = true
            active.decrementAndGet()
        }
    }
}
