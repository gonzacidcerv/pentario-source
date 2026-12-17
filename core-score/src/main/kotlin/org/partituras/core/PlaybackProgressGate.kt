package org.partituras.core

/** Prevents excessive UI redraws while PCM blocks continue rendering independently. */
class PlaybackProgressGate(sampleRate: Int, updatesPerSecond: Int = 7, initialFrame: Long = 0L) {
    init {
        require(sampleRate > 0 && updatesPerSecond in 1..60)
        require(initialFrame >= 0L)
    }

    private val intervalFrames = (sampleRate / updatesPerSecond).toLong().coerceAtLeast(1L)
    private var nextFrame = initialFrame

    /** Called with an absolute stream frame index, including resumed playback. */
    fun shouldPublish(frame: Long): Boolean {
        if (frame < nextFrame) return false
        nextFrame = frame + intervalFrames
        return true
    }
}
