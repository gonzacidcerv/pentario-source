package org.partituras.audio.smoke

import android.media.AudioTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import org.partituras.app.audio.OfflinePiano
import org.partituras.core.PlaybackPlan
import org.partituras.core.ScheduledNote

fun main() = runBlocking {
    val player = OfflinePiano()
    val plan = PlaybackPlan(listOf(ScheduledNote(60, 0.0, .35, "a", 1, 0)),
        emptyList(), .4)
    val one = async(Dispatchers.Default) { player.play(plan) { } }
    val two = async(Dispatchers.Default) { player.play(plan) { } }
    one.await(); two.await()
    check(AudioTrack.active.get() == 0)
    check(AudioTrack.maxActive.get() == 1) {
        "Hardware sessions overlapped: ${AudioTrack.maxActive.get()}"
    }
    // First audition cancelled while it is still writing; the second has to
    // wait until the first track is fully released.
    val first = async(Dispatchers.Default) { player.preview(60, 40) }
    delay(8)
    val second = async(Dispatchers.Default) { player.preview(60, 42) }
    first.cancelAndJoin()
    second.await()
    check(AudioTrack.active.get() == 0)
    check(AudioTrack.maxActive.get() == 1)
    check(AudioTrack.totalStarted.get() >= 3)
    val sampled = OfflinePiano {
        File("app/src/main/assets/soundbank/pentario-samples-v1.psb").readBytes()
    }
    sampled.preview(64, 40)
    sampled.useRecordedSounds = false
    sampled.preview(64, 40)
    check(AudioTrack.active.get() == 0)
    check(AudioTrack.maxActive.get() == 1)
    println("PASS Android audio stubs: sampled/fallback modes, serialization, cancellation and release")
}
