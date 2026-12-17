package org.partituras.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin
import kotlin.math.PI

class SampledPcmBankTest {
    private fun fixture(
        patch: TimbrePatch = TimbrePatch.PIANO, loop: Boolean = false
    ): ByteArray {
        val n = 1_600
        val data = ByteBuffer.allocate(20 + 24 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.put("PENTSM01".toByteArray(Charsets.US_ASCII))
        data.putInt(1).putInt(22_050).putInt(1)
        data.putInt(patch.ordinal).putInt(60).putInt(95)
        data.putInt(if (loop) 200 else 0).putInt(if (loop) 1_100 else 0).putInt(n)
        repeat(n) { i ->
            data.putShort((12_000 * sin(2 * PI * i / 37.0)).toInt().toShort())
        }
        return data.array()
    }

    @Test fun loaderValidatesBoundsAndCorruption() {
        val data = fixture()
        val bank = SampledPcmBank.decode(data)
        assertEquals(22_050, bank.sampleRate)
        assertEquals(60, bank.select(TimbrePatch.PIANO, 64, 94)!!.rootMidi)
        assertNull(bank.select(TimbrePatch.SAX, 60, 94))
        assertNull(bank.select(TimbrePatch.PIANO, 100, 94))
        try {
            SampledPcmBank.decode(data.copyOfRange(0, data.size - 4))
            fail("Truncated bank accepted")
        } catch (_: IllegalArgumentException) { }
        val corrupt = data.clone().apply { this[0] = 77 }
        try {
            SampledPcmBank.decode(corrupt)
            fail("Wrong magic accepted")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun prerecordedPianoIsDifferentFromSyntheticAndMissingPatchesFallback() {
        val bank = SampledPcmBank.decode(fixture())
        val note = ScheduledNote(60, 0.0, .8, "n", 1, 0, 95)
        val plan = PlaybackPlan(listOf(note), emptyList(), .85)
        val sampled = ShortArray(8_000).also { ScorePcmSynth(plan, sampledBank = bank).render(it) }
        val legacy = ShortArray(8_000).also { ScorePcmSynth(plan).render(it) }
        assertFalse("Recorded and synthetic PCM must differ", sampled.contentEquals(legacy))
        assertTrue(sampled.any { it.toInt() != 0 })
        assertTrue(sampled.all { it.toInt() in -32_767..32_767 })
        val flute = PlaybackPlan(listOf(note.copy(gmProgramZeroBased = 73)), emptyList(), .85)
        val originalFlute = ShortArray(4_096).also { ScorePcmSynth(flute).render(it) }
        val fallbackFlute = ShortArray(4_096).also {
            ScorePcmSynth(flute, sampledBank = bank).render(it)
        }
        assertTrue(fallbackFlute.contentEquals(originalFlute))
    }

    @Test fun sustainedSampleMatchesArbitrarySeekAndBlockRendering() {
        val bank = SampledPcmBank.decode(fixture(TimbrePatch.VIOLIN, true))
        val plan = PlaybackPlan(listOf(ScheduledNote(64, 0.0, 2.2, "held", 1, 40, 100)),
            emptyList(), 2.3)
        val reference = ShortArray(45_000).also { ScorePcmSynth(plan, sampledBank = bank).render(it) }
        val streamed = ShortArray(reference.size)
        val piece = ShortArray(300)
        val other = ScorePcmSynth(plan, sampledBank = bank)
        for (offset in streamed.indices step piece.size) {
            other.render(piece)
            piece.copyInto(streamed, offset)
        }
        assertTrue(reference.contentEquals(streamed))
        for (cursor in listOf(1_500, 7_000, 18_000, 31_000, 39_000)) {
            val resumed = ShortArray(512)
            ScorePcmSynth(plan, sampledBank = bank).apply { seek(cursor.toLong()) }.render(resumed)
            assertTrue("Failed seek $cursor", reference.copyOfRange(cursor, cursor + 512)
                .contentEquals(resumed))
        }
    }

    @Test fun bundledSoundsCoverAllThirteenPresetsAndProduceDifferentPcm() {
        val choices = listOf(
            File("app/src/main/assets/soundbank/pentario-samples-v1.psb"),
            File("../app/src/main/assets/soundbank/pentario-samples-v1.psb")
        )
        val file = choices.firstOrNull { it.isFile }
        // The MIT bank is generated during Gradle/GitHub build, not bundled in
        // the source-only ZIP. JUnit only runs this integration test once the
        // binary asset exists; all decoder unit fixtures run without it.
        org.junit.Assume.assumeTrue("MIT sample bank is not generated on this host", file != null)
        val bank = SampledPcmBank.decode(file!!.readBytes())
        for (patch in InstrumentTimbres.selectablePresets) {
            assertTrue("Missing recorded ${patch.displayName}",
                bank.select(patch, 64, 95) != null)
        }
        val waveforms = InstrumentTimbres.selectablePresets.map { patch ->
            val plan = PlaybackPlan(listOf(ScheduledNote(64, 0.0, .36,
                "heard", 1, patch.gmProgram!!, 100)), emptyList(), .4)
            ShortArray(7_500).also { ScorePcmSynth(plan, sampledBank = bank).render(it) }
        }
        waveforms.forEachIndexed { index, pcm ->
            assertTrue("Silent sampled patch $index", pcm.any { it.toInt() != 0 })
            for (j in 0 until index) assertFalse("Identical sampled patches $index and $j",
                pcm.contentEquals(waveforms[j]))
        }
    }
}
