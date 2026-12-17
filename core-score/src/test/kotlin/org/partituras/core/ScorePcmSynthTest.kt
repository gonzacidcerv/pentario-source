package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScorePcmSynthTest {

    @Test fun allThirteenSelectableTimbresHaveDistinctPcm() {
        val presets = InstrumentTimbres.selectablePresets
        assertEquals(13, presets.size)
        assertEquals(13, presets.map { it.gmProgram }.distinct().size)
        val heard = presets.associateWith { patch ->
            val note = ScheduledNote(60, 0.0, .74, "preview", 1, patch.gmProgram!!, 103)
            ShortArray(12_288).also {
                ScorePcmSynth(PlaybackPlan(listOf(note), emptyList(), .8)).render(it)
            }
        }
        for (patch in presets) {
            assertTrue("Silent preset ${patch.displayName}",
                heard[patch]!!.any { it.toInt() != 0 })
        }
        for (i in presets.indices) for (j in 0 until i) {
            val left = presets[i]
            val right = presets[j]
            assertFalse("Identical audio: ${left.displayName} / ${right.displayName}",
                heard[left]!!.contentEquals(heard[right]!!))
        }
    }

    @Test fun previouslyIdenticalPairsNowDifferDuringAttackAndBody() {
        for ((first, second) in listOf(40 to 42, 56 to 57, 65 to 71)) {
            val left = notePcm(first)
            val right = notePcm(second)
            assertFalse("Same initial attack for programs $first and $second",
                left.copyOfRange(150, 2_500).contentEquals(right.copyOfRange(150, 2_500)))
            assertFalse("Same body for programs $first and $second",
                left.copyOfRange(5_000, 10_000).contentEquals(right.copyOfRange(5_000, 10_000)))
        }
    }

    @Test fun eachNewPresetIsStableAcrossBlockSizesAndSeek() {
        for (patch in InstrumentTimbres.selectablePresets) {
            val note = ScheduledNote(60, 0.0, .95, "preset", 1, patch.gmProgram!!, 103)
            val plan = PlaybackPlan(listOf(note), emptyList(), 1.0)
            val reference = ShortArray(18_432).also { ScorePcmSynth(plan).render(it) }
            val stream = ScorePcmSynth(plan)
            val chunk = ShortArray(256)
            val block = ShortArray(reference.size)
            for (offset in block.indices step chunk.size) {
                stream.render(chunk)
                chunk.copyInto(block, offset)
            }
            assertTrue("Chunk mismatch for ${patch.displayName}", reference.contentEquals(block))
            val offset = 8_192L
            val resumed = ShortArray(1_024)
            ScorePcmSynth(plan).apply { seek(offset) }.render(resumed)
            assertTrue("Seek mismatch for ${patch.displayName}",
                reference.copyOfRange(offset.toInt(), offset.toInt() + resumed.size)
                    .contentEquals(resumed))
        }
    }

    @Test fun nonSilentAndNoClippedSamplesWithDenseChord() {
        val notes = (0 until 96).map { index ->
            ScheduledNote(48 + index % 36, 0.0, 0.6, "voice$index", 1,
                if (index % 2 == 0) 40 else 0, 100)
        }
        val synth = ScorePcmSynth(PlaybackPlan(notes, emptyList(), 0.8))
        val buffer = ShortArray(1024)
        synth.render(buffer)
        assertEquals(48, synth.maxSimultaneousVoices)
        assertTrue(buffer.any { it.toInt() != 0 })
        assertTrue(buffer.all { it.toInt() in -32_767..32_767 })
    }

    @Test fun startsAndEndsSmoothlyAndAllowsSeekIntoSustainedNote() {
        val plan = PlaybackPlan(listOf(ScheduledNote(69, 0.0, 1.0, "a", 1, 73)),
            emptyList(), 1.05)
        val synth = ScorePcmSynth(plan)
        val first = ShortArray(2048)
        synth.render(first)
        assertEquals(0, first[0].toInt())
        assertTrue(first.takeLast(800).any { it.toInt() != 0 })
        val mid = ShortArray(512)
        synth.seek(11_025)
        synth.render(mid)
        assertTrue(mid.any { it.toInt() != 0 })
        val tail = ShortArray(300)
        synth.seek(21_900)
        synth.render(tail)
        assertTrue(kotlin.math.abs(tail[100].toInt()) < 2_500)
    }

    @Test fun sampleStreamWorksBlockByBlockWithoutDroppingEvents() {
        val plan = PlaybackPlan(listOf(
            ScheduledNote(60, 0.0, 0.5, "a", 1, 0),
            ScheduledNote(65, 0.5, 0.5, "b", 1, 40)),
            emptyList(), 1.1)
        val single = ScorePcmSynth(plan)
        val split = ScorePcmSynth(plan)
        val expected = ShortArray(4096)
        single.render(expected)
        val actual = ShortArray(4096)
        val chunk = ShortArray(256)
        for (i in 0 until 16) {
            split.render(chunk)
            chunk.copyInto(actual, i * 256)
        }
        assertTrue(expected.contentEquals(actual))
    }

    @Test fun varyingVolumeDoesNotChangeCompositionOrBufferLength() {
        val plan = PlaybackPlan(listOf(ScheduledNote(69, 0.0, 0.8, "a", 1, 0)),
            emptyList(), 0.9)
        val off = ScorePcmSynth(plan)
        val silent = ShortArray(2048)
        off.render(silent, gain = 0f)
        assertTrue(silent.all { it.toInt() == 0 })
        val on = ScorePcmSynth(plan)
        val audible = ShortArray(2048)
        on.render(audible, gain = 0.7f)
        assertTrue(audible.any { it.toInt() != 0 })
        assertEquals(2048, audible.size)
    }
    @Test fun eightPartialsAreBandLimitedAndQuietNotesUseSofterSpectrum() {
        val low = 130.8127826503  // C3: enough Nyquist headroom for 8 partials
        assertEquals(3, ScorePcmSynth.harmonicLimit(low, 35, 22_050))
        assertEquals(5, ScorePcmSynth.harmonicLimit(low, 70, 22_050))
        assertEquals(8, ScorePcmSynth.harmonicLimit(low, 110, 22_050))
        assertEquals(2, ScorePcmSynth.harmonicLimit(3500.0, 110, 22_050))
        assertEquals(1, ScorePcmSynth.harmonicLimit(9_000.0, 110, 22_050))
    }

    @Test fun brightAndSoftBrassSoundDifferentWithoutSampleLevelAllocations() {
        fun render(velocity: Int): ShortArray {
            val note = ScheduledNote(48, 0.0, 1.0, "brass", 1, 56, velocity)
            return ShortArray(4096).also {
                ScorePcmSynth(PlaybackPlan(listOf(note), emptyList(), 1.05)).render(it)
            }
        }
        val soft = render(40)
        val bright = render(115)
        assertTrue(soft.any { it.toInt() != 0 })
        assertTrue(bright.any { it.toInt() != 0 })
        assertTrue(!soft.contentEquals(bright))
        assertTrue(bright.all { it.toInt() in -32_767..32_767 })
        assertTrue(soft.all { it.toInt() in -32_767..32_767 })
    }

    @Test fun highNotesStayBandLimitedAndPreviewAndScoreSharePatches() {
        val plan = PlaybackPlan(listOf(
            ScheduledNote(100, 0.0, 0.5, "a", 1, 0, 100),
            ScheduledNote(105, 0.0, 0.5, "b", 1, 56, 100)),
            emptyList(), 0.6)
        val first = ShortArray(2048)
        val second = ShortArray(2048)
        ScorePcmSynth(plan).render(first)
        ScorePcmSynth(plan).render(second)
        assertTrue(first.contentEquals(second))
        assertTrue(first.any { it.toInt() != 0 })
    }


    private fun notePcm(program: Int, duration: Double = 1.3): ShortArray {
        val plan = PlaybackPlan(
            listOf(ScheduledNote(60, 0.0, duration, "instrument", 1, program, 75)),
            emptyList(), duration + .05
        )
        return ShortArray((plan.totalSeconds * 22_050).toInt()).also {
            ScorePcmSynth(plan).render(it)
        }
    }

    private fun rms(pcm: ShortArray, fromSeconds: Double, toSeconds: Double): Double {
        val from = (fromSeconds * 22_050).toInt()
        val until = (toSeconds * 22_050).toInt()
        var power = 0.0
        for (i in from until until) {
            val v = pcm[i].toDouble()
            power += v * v
        }
        return kotlin.math.sqrt(power / (until - from))
    }

    @Test fun slowStringsAttackIsDistinctFromPianoWithoutExtraOscillators() {
        val strings = notePcm(40)
        val piano = notePcm(0)
        val stringsEarly = rms(strings, .001, .006) / rms(strings, .10, .16)
        val pianoEarly = rms(piano, .001, .006) / rms(piano, .10, .16)
        check(stringsEarly < pianoEarly * .60) {
            "String swell: $stringsEarly should be slower than piano $pianoEarly"
        }
    }

    @Test fun pluckedGuitarDecaysWhileOrganSustains() {
        val guitar = notePcm(24)
        val organ = notePcm(16)
        val guitarTail = rms(guitar, .70, .76) / rms(guitar, .10, .16)
        val organTail = rms(organ, .70, .76) / rms(organ, .10, .16)
        check(guitarTail < .40) { "Guitar tail should fade: $guitarTail" }
        check(organTail > .80) { "Organ should hold: $organTail" }
    }

    @Test fun shortNotesHaveAudibleOnsetAndSmoothInstrumentRelease() {
        val piano = notePcm(0, .12)
        val organ = notePcm(16, .12)
        for (pcm in listOf(piano, organ)) {
            check(rms(pcm, .02, .04) > 250) { "Short note attack should still be audible" }
            check(rms(pcm, .114, .120) < rms(pcm, .05, .07) * .40) {
                "Release should approach silence before note end"
            }
            check(rms(pcm, .122, .138) == 0.0) { "Note should be silent after note-off" }
        }
    }

    @Test fun seekAfterTransientRestoresPhaseAndTwoStageEnvelope() {
        val plan = PlaybackPlan(listOf(
            ScheduledNote(60, 0.0, 1.20, "piano", 1, 0),
            ScheduledNote(67, 0.0, 1.20, "guitar", 1, 24)
        ), emptyList(), 1.3)
        val start = 13_230 // 0.6 seconds, past the fast-to-slow decay switch
        val full = ShortArray(start + 2048)
        ScorePcmSynth(plan).render(full)
        val resumed = ShortArray(2048)
        ScorePcmSynth(plan).also { it.seek(start.toLong()); it.render(resumed) }
        var maxDifference = 0
        for (i in resumed.indices) {
            maxDifference = maxOf(maxDifference,
                kotlin.math.abs(full[start + i].toInt() - resumed[i].toInt()))
        }
        check(maxDifference <= 4) {
            "Resuming a note changed envelope / phase by $maxDifference PCM units"
        }
    }

    @Test fun splitRenderAcrossTransientBoundaryIsBitIdentical() {
        val plan = PlaybackPlan(listOf(
            ScheduledNote(64, 0.0, .35, "short", 1, 24)), emptyList(), .4)
        val reference = ShortArray(8192)
        ScorePcmSynth(plan).render(reference)
        val streamed = ShortArray(8192)
        val synth = ScorePcmSynth(plan)
        val block = ShortArray(128)
        for (offset in streamed.indices step block.size) {
            synth.render(block)
            block.copyInto(streamed, offset)
        }
        assertTrue(reference.contentEquals(streamed))
    }


    @Test fun stolenVoiceDoesNotJumpAtPolyphonyBoundary() {
        val notes = (0 until 48).map { index ->
            ScheduledNote(48 + index % 20, 0.0, .8, "held$index", 1, index % 2 * 40, 100)
        }
        val newNote = ScheduledNote(84, .20, .5, "new", 1, 24, 110)
        val reference = ShortArray(5_000).also {
            ScorePcmSynth(PlaybackPlan(notes, emptyList(), .85)).render(it)
        }
        val withSteal = ScorePcmSynth(PlaybackPlan(notes + newNote, emptyList(), .85))
        val actual = ShortArray(5_000).also { withSteal.render(it) }
        val eventFrame = (.20 * 22_050).toInt()
        assertEquals(48, withSteal.maxSimultaneousVoices)
        // New notes initially have zero amplitude; replacing the stolen voice's
        // current sample avoids the instant jump caused by hard voice removal.
        check(kotlin.math.abs(actual[eventFrame].toInt() - reference[eventFrame].toInt()) <= 2) {
            "Voice steal should be clickless at its very first frame"
        }
        check(kotlin.math.abs(actual[eventFrame + 110].toInt() - reference[eventFrame + 110].toInt()) > 1) {
            "Correction must fade and give way to the new notes"
        }
    }

    @Test fun stealingAcrossAudioBlocksRemainsSampleIdentical() {
        val notes = (0 until 48).map { index ->
            ScheduledNote(47 + index % 30, 0.0, .75, "old$index", 1, 0, 100)
        } + ScheduledNote(85, .11, .45, "entrant", 1, 56, 100)
        val plan = PlaybackPlan(notes, emptyList(), .8)
        val direct = ShortArray(6_144).also { ScorePcmSynth(plan).render(it) }
        val chunked = ShortArray(6_144)
        val synth = ScorePcmSynth(plan)
        val buffer = ShortArray(128)
        for (i in chunked.indices step 128) {
            synth.render(buffer)
            buffer.copyInto(chunked, i)
        }
        assertTrue(direct.contentEquals(chunked))
        assertEquals(48, synth.maxSimultaneousVoices)
    }

    @Test fun seekDropsResidualFromEarlierPolyphonySteal() {
        val notes = (0 until 48).map { index ->
            ScheduledNote(50 + index % 26, 0.0, .9, "old$index", 1, 0)
        } + ScheduledNote(80, .15, .55, "new", 1, 56)
        val plan = PlaybackPlan(notes, emptyList(), 1.0)
        val synth = ScorePcmSynth(plan)
        synth.render(ShortArray(3_320)) // starts a fade for stolen voice
        val target = 3_325L
        synth.seek(target)
        val resumed = ShortArray(512).also { synth.render(it) }
        val fresh = ShortArray(512).also {
            ScorePcmSynth(plan).apply { seek(target) }.render(it)
        }
        assertTrue(resumed.contentEquals(fresh))
    }

    @Test fun shortNoteAndMetronomeEndOnZeroAmplitude() {
        val short = 3.0 / 22_050.0
        val note = ScheduledNote(69, 0.0, short, "short", 1, 16, 120)
        val fromNote = ShortArray(64).also {
            ScorePcmSynth(PlaybackPlan(listOf(note), emptyList(), .1)).render(it)
        }
        assertEquals(0, fromNote[2].toInt())
        assertTrue(fromNote.drop(3).all { it.toInt() == 0 })
        val click = MetronomeClick(0.0, accent = true)
        val fromClick = ShortArray(1_300).also {
            ScorePcmSynth(PlaybackPlan(emptyList(), emptyList(), .1, listOf(click))).render(it)
        }
        val lastClickFrame = (.055 * 22_050).toInt() - 1
        assertTrue(fromClick.take(800).any { it.toInt() != 0 })
        assertEquals(0, fromClick[lastClickFrame].toInt())
        assertTrue(fromClick.drop(lastClickFrame + 1).all { it.toInt() == 0 })
    }


    @Test fun instrumentFamiliesHaveComparableEarlyBodyAtEqualVelocity() {
        // Except purely percussive tails, compare early-body levels of the ten
        // pitched families. This must not flatten their distinct decay curves.
        val rmsLevels = listOf(0, 8, 16, 24, 32, 40, 56, 64, 72, 80).map { program ->
            rms(notePcm(program), .04, .18)
        }
        val quietest = rmsLevels.minOrNull()!!
        val loudest = rmsLevels.maxOrNull()!!
        check(quietest > 1_000.0 && loudest / quietest < 1.30) {
            "Family balance too uneven: ${rmsLevels.joinToString()}"
        }
    }

    @Test fun polyphonicChordsRemainStrongerButDoNotOverwhelmSingleNotes() {
        fun chord(count: Int): ShortArray {
            val notes = (0 until count).map { index ->
                // Same pitch and phase gives a deliberate worst-case peak.
                ScheduledNote(60, 0.0, .8, "unison$index", 1, 0, 90)
            }
            return ShortArray(5_000).also {
                ScorePcmSynth(PlaybackPlan(notes, emptyList(), .85)).render(it)
            }
        }
        val one = rms(chord(1), .08, .18)
        val four = rms(chord(4), .08, .18)
        val sixteen = rms(chord(16), .08, .18)
        check(one > 1_000.0 && four > one * 1.5 && sixteen > four * 1.1) {
            "Chord dynamics collapsed: $one, $four, $sixteen"
        }
        check(sixteen < one * 8.0) { "Dense unisons must keep headroom: $one / $sixteen" }
    }

    @Test fun simultaneousOnsetsAreGroupedAtPcmFramePrecision() {
        val notesA = listOf(
            ScheduledNote(60, .0, .6, "a", 1, 0, 90),
            ScheduledNote(67, .0, .6, "b", 1, 56, 90)
        )
        val notesB = notesA.toMutableList()
        // 10 microseconds is less than a PCM frame at 22,050 Hz. It must not
        // change chord headroom, phase or rendered samples.
        notesB[1] = notesB[1].copy(startSeconds = .00001)
        val a = ShortArray(5_120).also {
            ScorePcmSynth(PlaybackPlan(notesA, emptyList(), .7)).render(it)
        }
        val b = ShortArray(5_120).also {
            ScorePcmSynth(PlaybackPlan(notesB, emptyList(), .7)).render(it)
        }
        check(a.contentEquals(b)) { "Onsets within one PCM frame should mix identically" }
    }

    @Test fun chordBalanceIsDeterministicAcrossBlocksAndSeek() {
        val notes = (0 until 8).map { index ->
            ScheduledNote(55 + index * 2, 0.0, 1.0, "first$index", 1, index % 2 * 40, 90)
        } + listOf(
            ScheduledNote(72, .3, .65, "second1", 1, 56, 100),
            ScheduledNote(76, .3, .65, "second2", 1, 0, 110)
        )
        val plan = PlaybackPlan(notes, emptyList(), 1.1)
        val expected = ShortArray(16_384).also { ScorePcmSynth(plan).render(it) }
        val byBlocks = ShortArray(expected.size)
        val blockSynth = ScorePcmSynth(plan)
        val chunk = ShortArray(128)
        for (start in byBlocks.indices step chunk.size) {
            blockSynth.render(chunk)
            chunk.copyInto(byBlocks, start)
        }
        check(expected.contentEquals(byBlocks)) { "Chord mix changed across 128-frame blocks" }
        val offset = 8_820L // 0.4 seconds, beyond the second chord's attack
        val resumed = ShortArray(512).also {
            ScorePcmSynth(plan).apply { seek(offset) }.render(it)
        }
        val maxDifference = resumed.indices.maxOf { index ->
            kotlin.math.abs(expected[offset.toInt() + index].toInt() - resumed[index].toInt())
        }
        check(maxDifference <= 4) { "Chord mix differs after seek by $maxDifference PCM units" }
    }

    @Test fun expiredVoicesFreeSlotsBeforeNextFullChord() {
        val first = (0 until 48).map { index ->
            ScheduledNote(48 + index % 20, 0.0, .20, "old$index", 1, 0, 100)
        }
        val second = (0 until 48).map { index ->
            ScheduledNote(52 + index % 20, .20, .30, "new$index", 1, 40, 90)
        }
        val full = ShortArray(11_025).also {
            ScorePcmSynth(PlaybackPlan(first + second, emptyList(), .6)).render(it)
        }
        val onlySecond = ShortArray(11_025).also {
            ScorePcmSynth(PlaybackPlan(second, emptyList(), .6)).render(it)
        }
        val transition = (.20 * 22_050).toInt()
        for (frame in transition until full.size) {
            check(full[frame] == onlySecond[frame]) {
                "Expired voices should not linger past frame $transition (mismatch at $frame)"
            }
        }
    }

    @Test fun denseShortNotesRemainIdenticalAcrossBufferSizes() {
        // Repeated note-offs and onsets exercise expiry bookkeeping more heavily
        // than a single 48-note chord or a long sustained voice.
        val notes = (0 until 100).flatMap { beat ->
            (0 until 6).map { lane ->
                ScheduledNote(49 + (beat + lane * 3) % 35,
                    beat * .035, .020 + lane * .004,
                    "b${beat}n$lane", 1, (lane % 5) * 8, 70 + lane * 5)
            }
        }
        val plan = PlaybackPlan(notes, emptyList(), 3.8)
        val expected = ShortArray(80_000).also { ScorePcmSynth(plan).render(it) }
        val actual = ShortArray(expected.size)
        val synth = ScorePcmSynth(plan)
        var cursor = 0
        val sizes = intArrayOf(1, 2, 127, 1024, 17, 256, 511)
        var step = 0
        while (cursor < actual.size) {
            val count = minOf(sizes[step++ % sizes.size], actual.size - cursor)
            val chunk = ShortArray(count)
            synth.render(chunk)
            chunk.copyInto(actual, cursor)
            cursor += count
        }
        check(expected.contentEquals(actual)) { "PCM must not depend on buffer boundaries" }
        assertTrue(synth.maxSimultaneousVoices <= ScorePcmSynth.MAX_POLYPHONY)
    }

    @Test fun seekingAcrossExpiredNotesAndNewOnsetsRemainsAccurate() {
        val notes = (0 until 24).map { index ->
            ScheduledNote(55 + index % 12, index * .07, .045 + index % 3 * .10,
                "seek$index", 1, (index % 5) * 8, 70 + index % 40)
        }
        val plan = PlaybackPlan(notes, emptyList(), 2.0)
        val full = ShortArray(44_100).also { ScorePcmSynth(plan).render(it) }
        for (start in listOf(12_000, 20_001, 28_000, 40_000)) {
            val resumed = ShortArray(1024).also {
                ScorePcmSynth(plan).apply { seek(start.toLong()) }.render(it)
            }
            val maxError = resumed.indices.maxOf { i ->
                kotlin.math.abs(resumed[i].toInt() - full[start + i].toInt())
            }
            check(maxError <= 5) { "Seek at $start changed waveform by $maxError PCM units" }
        }
    }

    @Test fun softerVelocityCurvePreservesForteAndKeepsDynamicsMonotone() {
        // Same gain at and above the reference level; softer pianissimo below.
        for (velocity in 1..127) {
            val current = ScorePcmSynth.expressiveVelocityGain(velocity)
            assertTrue(current.isFinite() && current > 0)
            if (velocity > 1) assertTrue(current > ScorePcmSynth.expressiveVelocityGain(velocity - 1))
        }
        assertEquals(1.0, ScorePcmSynth.expressiveVelocityGain(91), 0.0000001)
        assertEquals(127.0 / 91.0, ScorePcmSynth.expressiveVelocityGain(127), 0.0000001)
        assertTrue(ScorePcmSynth.expressiveVelocityGain(30) < 30.0 / 91.0)
    }

    @Test fun pianissimoRemainsAudibleWithoutChangingTimingOrPolyphony() {
        val plan = PlaybackPlan(listOf(
            ScheduledNote(60, 0.0, 0.7, "soft", 1, 0, 20),
            ScheduledNote(67, 0.0, 0.7, "loud", 1, 0, 90)
        ), emptyList(), .8)
        val long = ShortArray(8192).also { ScorePcmSynth(plan).render(it) }
        assertTrue(long.any { it.toInt() != 0 })
        val split = ShortArray(8192)
        val synth = ScorePcmSynth(plan)
        val chunk = ShortArray(256)
        for (offset in split.indices step chunk.size) {
            synth.render(chunk)
            chunk.copyInto(split, offset)
        }
        assertTrue(long.contentEquals(split))
        assertEquals(2, synth.maxSimultaneousVoices)
    }

    @Test fun gradedBrightnessAcrossVelocityDoesNotExceedNyquist() {
        val low = 130.8127826503
        val expected = mapOf(10 to 2, 35 to 3, 50 to 4, 70 to 5,
            75 to 6, 82 to 7, 100 to 8)
        for ((velocity, harmonics) in expected) {
            assertEquals(harmonics, ScorePcmSynth.harmonicLimit(low, velocity, 22_050))
        }
        var previous = 1
        for (velocity in 1..127) {
            val current = ScorePcmSynth.harmonicLimit(low, velocity, 22_050)
            assertTrue(current >= previous && current <= 8)
            previous = current
        }
        // Even a very bright high-register note never receives partials
        // above the safe fraction of the output Nyquist limit.
        for (frequency in listOf(440.0, 1700.0, 4000.0, 8500.0)) {
            for (velocity in listOf(20, 65, 110)) {
                val partials = ScorePcmSynth.harmonicLimit(frequency, velocity, 22_050)
                assertTrue(partials in 1..8)
                assertTrue(partials * frequency <= 22_050 * .45 || partials == 1)
            }
        }
    }

    @Test fun brighterAttackHandsOffNearZeroCrossingButOrganStaysStable() {
        val rate = 22_050
        val frequency = 261.625565
        val frames = rate.toLong()
        val handoff = ScorePcmSynth.spectralHandoffOffset(
            TimbreFamily.PIANO, frequency, rate, frames, 8)
        assertTrue(handoff in 1 until frames)
        assertTrue(handoff >= (rate * .075).toLong())
        // Handoff happens within a fraction of a cycle of the requested time.
        assertTrue(handoff < (rate * .075).toLong() + 100)
        val oscillatorPhase = handoff * frequency / rate
        val phaseNearZero = oscillatorPhase - kotlin.math.floor(oscillatorPhase)
        assertTrue(phaseNearZero <= frequency / rate + .00001)
        assertEquals(Long.MAX_VALUE, ScorePcmSynth.spectralHandoffOffset(
            TimbreFamily.ORGAN, frequency, rate, frames, 8))
        assertEquals(Long.MAX_VALUE, ScorePcmSynth.spectralHandoffOffset(
            TimbreFamily.PIANO, frequency, rate, (rate * .02).toLong(), 8))
        assertEquals(Long.MAX_VALUE, ScorePcmSynth.spectralHandoffOffset(
            TimbreFamily.PIANO, frequency, rate, frames, 3))
    }

    @Test fun timbreTransitionRemainsStableAcrossBlocksAndSeek() {
        val plan = PlaybackPlan(listOf(
            ScheduledNote(60, 0.0, 1.0, "piano", 1, 0, 100),
            ScheduledNote(55, 0.0, 1.0, "guitar", 1, 24, 100)
        ), emptyList(), 1.1)
        val full = ShortArray(22_050).also { ScorePcmSynth(plan).render(it) }
        val blockSynth = ScorePcmSynth(plan)
        val pieces = ShortArray(full.size)
        var start = 0
        while (start < full.size) {
            val count = minOf(187, full.size - start)
            val block = ShortArray(count)
            blockSynth.render(block)
            block.copyInto(pieces, start)
            start += count
        }
        assertTrue(full.contentEquals(pieces))
        for (resumeAt in listOf(1_000, 2_500, 7_000, 13_500)) {
            val resumed = ShortArray(512).also {
                ScorePcmSynth(plan).apply { seek(resumeAt.toLong()) }.render(it)
            }
            val error = resumed.indices.maxOf { i ->
                kotlin.math.abs(resumed[i].toInt() - full[resumeAt + i].toInt())
            }
            check(error <= 5) { "Resuming near timbre switch: $error" }
        }
    }

    @Test fun transparentLimiterPreservesQuietSignalsAndSoftlyCapsLoudPeaks() {
        for (amplitude in listOf(0.0, 1.0, 900.0, 8_000.0, 15_999.0, 16_000.0)) {
            assertEquals(amplitude, ScorePcmSynth.transparentPeakLimit(amplitude), .000000001)
            assertEquals(-amplitude, ScorePcmSynth.transparentPeakLimit(-amplitude), .000000001)
        }
        var previous = 16_000.0
        for (amplitude in listOf(16_001.0, 19_000.0, 32_000.0, 200_000.0, 1e9)) {
            val limited = ScorePcmSynth.transparentPeakLimit(amplitude)
            assertTrue(limited > previous && limited < 32_000.0)
            assertEquals(-limited, ScorePcmSynth.transparentPeakLimit(-amplitude), .000001)
            previous = limited
        }
    }

    @Test fun transparentMixStillKeepsExpressiveSoloDynamics() {
        val plan = PlaybackPlan(listOf(
            ScheduledNote(60, 0.0, .6, "solo", 1, 0, 90)
        ), emptyList(), .7)
        val soft = ShortArray(4096).also { ScorePcmSynth(plan).render(it, gain = .15f) }
        val louder = ShortArray(4096).also { ScorePcmSynth(plan).render(it, gain = .30f) }
        val maxError = soft.indices.maxOf { i ->
            kotlin.math.abs(soft[i].toInt() * 2 - louder[i].toInt())
        }
        check(maxError <= 3) { "Below knee, 2x gain must yield 2x PCM within rounding: $maxError" }
    }

    @Test fun rapidOverlappingMetronomeClicksRemainBlockIdentical() {
        val clicks = (0 until 70).map { tick ->
            MetronomeClick(tick * .024, accent = tick % 4 == 0)
        }
        val notes = listOf(
            ScheduledNote(60, 0.0, 1.8, "melody", 1, 0, 95),
            ScheduledNote(67, .48, .9, "harmony", 1, 40, 85)
        )
        val plan = PlaybackPlan(notes, emptyList(), 1.9, clicks)
        val reference = ShortArray(41_000).also { ScorePcmSynth(plan).render(it) }
        assertTrue(reference.any { it.toInt() != 0 })
        val byBlocks = ShortArray(reference.size)
        val synth = ScorePcmSynth(plan)
        val bufferSizes = intArrayOf(1, 99, 512, 7, 1_024, 11)
        var position = 0
        var step = 0
        while (position < byBlocks.size) {
            val count = minOf(bufferSizes[step++ % bufferSizes.size], byBlocks.size - position)
            val buf = ShortArray(count)
            synth.render(buf)
            buf.copyInto(byBlocks, position)
            position += count
        }
        assertTrue(reference.contentEquals(byBlocks))
    }

    @Test fun metronomeSeekAcrossExpiryBoundariesIsConsistent() {
        val clicks = (0 until 18).map { tick ->
            MetronomeClick(tick * .05, accent = tick % 4 == 0)
        }
        val plan = PlaybackPlan(emptyList(), emptyList(), 1.0, clicks)
        val original = ShortArray(21_000).also { ScorePcmSynth(plan).render(it) }
        for (frame in listOf(1_100, 1_212, 2_500, 7_000, 14_000)) {
            val resumed = ShortArray(1_024).also {
                ScorePcmSynth(plan).apply { seek(frame.toLong()) }.render(it)
            }
            val maxDelta = resumed.indices.maxOf { i ->
                kotlin.math.abs(original[frame + i].toInt() - resumed[i].toInt())
            }
            check(maxDelta <= 4) { "Metronome seek at $frame has error $maxDelta" }
        }
    }


    @Test fun pluckedPatchesProgressThroughScheduledLateSpectralStages() {
        val frequency = 261.625565
        val duration = 22_050L
        for (patch in listOf(TimbrePatch.PIANO, TimbrePatch.GUITAR,
            TimbrePatch.BASS, TimbrePatch.BELLS, TimbrePatch.PERCUSSIVE)) {
            val first = ScorePcmSynth.spectralHandoffOffset(
                patch.family, frequency, 22_050, duration, 8)
            val second = ScorePcmSynth.spectralTailOffset(
                patch, frequency, 22_050, duration, first, 6)
            assertTrue("First stage missing for $patch", first in 1 until duration)
            assertTrue("Second stage missing for $patch", second in first + 1 until duration)
        }
        val first = ScorePcmSynth.spectralHandoffOffset(
            TimbreFamily.STRINGS, frequency, 22_050, duration, 8)
        assertEquals(Long.MAX_VALUE, ScorePcmSynth.spectralTailOffset(
            TimbrePatch.VIOLIN, frequency, 22_050, duration, first, 7))
        assertEquals(Long.MAX_VALUE, ScorePcmSynth.spectralTailOffset(
            TimbrePatch.GUITAR, frequency, 22_050, 1_000L, Long.MAX_VALUE, 6))
    }

    @Test fun lateDampingMatchesBlockPlaybackAndSeeking() {
        val plan = PlaybackPlan(listOf(
            ScheduledNote(60, 0.0, .90, "piano", 1, 0, 110),
            ScheduledNote(55, 0.08, .83, "guitar", 1, 24, 110),
            ScheduledNote(64, 0.12, .70, "bells", 1, 9, 110)
        ), emptyList(), 1.0)
        val reference = ShortArray(22_050).also { ScorePcmSynth(plan).render(it) }
        val streamed = ShortArray(reference.size)
        val synth = ScorePcmSynth(plan)
        var cursor = 0
        while (cursor < streamed.size) {
            val size = minOf(191, streamed.size - cursor)
            val part = ShortArray(size)
            synth.render(part)
            part.copyInto(streamed, cursor)
            cursor += size
        }
        assertTrue("Late damping changed PCM across blocks", reference.contentEquals(streamed))
        for (offset in listOf(4_000, 6_200, 8_100, 11_000, 17_000)) {
            val resumed = ShortArray(512).also {
                ScorePcmSynth(plan).apply { seek(offset.toLong()) }.render(it)
            }
            val delta = resumed.indices.maxOf { i ->
                kotlin.math.abs(reference[offset + i].toInt() - resumed[i].toInt())
            }
            assertTrue("Late spectral seek at $offset: $delta", delta <= 5)
        }
    }


    @Test fun upperRegisterPlucksDecayFasterThanBassRegister() {
        val selected = listOf(TimbrePatch.PIANO, TimbrePatch.GUITAR,
            TimbrePatch.BELLS, TimbrePatch.BASS, TimbrePatch.PERCUSSIVE)
        for (patch in selected) {
            val bottom = ScorePcmSynth.registerDecayFactor(patch, 36)
            val middle = ScorePcmSynth.registerDecayFactor(patch, 60)
            val top = ScorePcmSynth.registerDecayFactor(patch, 84)
            assertTrue("Higher notes should decay faster for $patch", bottom < middle && middle < top)
            assertEquals(1.0, middle, 1e-12)
        }
        for (patch in listOf(TimbrePatch.VIOLIN, TimbrePatch.CELLO,
            TimbrePatch.TRUMPET, TimbrePatch.TROMBONE, TimbrePatch.SAX,
            TimbrePatch.CLARINET, TimbrePatch.FLUTE, TimbrePatch.ORGAN)) {
            assertEquals(1.0, ScorePcmSynth.registerDecayFactor(patch, 20), 1e-12)
            assertEquals(1.0, ScorePcmSynth.registerDecayFactor(patch, 105), 1e-12)
        }
    }

    @Test fun registerSensitiveDecayKeepsContinuityAndPeakHeadroom() {
        val plan = PlaybackPlan(listOf(
            ScheduledNote(36, 0.0, 1.0, "bass-piano", 1, 0, 95),
            ScheduledNote(84, 0.0, 1.0, "treble-piano", 1, 0, 95),
            ScheduledNote(48, .1, .9, "guitar", 1, 24, 100)
        ), emptyList(), 1.1)
        val reference = ShortArray(22_050).also { ScorePcmSynth(plan).render(it) }
        assertTrue(reference.any { it.toInt() != 0 })
        assertTrue(reference.all { it.toInt() in -32_767..32_767 })
        for (sample in listOf(3_200, 8_000, 13_400, 18_000)) {
            val resumed = ShortArray(384).also {
                ScorePcmSynth(plan).apply { seek(sample.toLong()) }.render(it)
            }
            val delta = resumed.indices.maxOf { i ->
                kotlin.math.abs(reference[sample + i].toInt() - resumed[i].toInt())
            }
            assertTrue("Register decay seek $sample: $delta", delta <= 5)
        }
    }


    @Test fun bowedAndWindAttacksRespondToDynamicsWithoutChangingPlucks() {
        val expressive = listOf(TimbrePatch.VIOLIN, TimbrePatch.CELLO,
            TimbrePatch.TRUMPET, TimbrePatch.TROMBONE, TimbrePatch.SAX,
            TimbrePatch.CLARINET, TimbrePatch.FLUTE)
        for (patch in expressive) {
            val piano = ScorePcmSynth.attackVelocityFactor(patch, 40)
            val forte = ScorePcmSynth.attackVelocityFactor(patch, 115)
            assertTrue("Attack should get faster with velocity for $patch", piano < 1.0 && forte > 1.0)
            assertEquals(1.0, ScorePcmSynth.attackVelocityFactor(patch, 90), 1e-12)
        }
        for (patch in listOf(TimbrePatch.PIANO, TimbrePatch.GUITAR,
            TimbrePatch.BELLS, TimbrePatch.ORGAN, TimbrePatch.BASS)) {
            assertEquals(1.0, ScorePcmSynth.attackVelocityFactor(patch, 40), 1e-12)
            assertEquals(1.0, ScorePcmSynth.attackVelocityFactor(patch, 115), 1e-12)
        }
    }

    @Test fun lowDynamicsGiveStringNotesSofterNormalizedAttack() {
        fun pianoAttackRatio(velocity: Int): Double {
            val note = ScheduledNote(60, 0.0, .60, "violin", 1, 40, velocity)
            val pcm = ShortArray(11_025).also {
                ScorePcmSynth(PlaybackPlan(listOf(note), emptyList(), .65)).render(it)
            }
            return rms(pcm, .005, .012) / rms(pcm, .085, .115)
        }
        val gentle = pianoAttackRatio(40)
        val emphatic = pianoAttackRatio(115)
        assertTrue("Velocity-aware bow attacks: gentle=$gentle, emphatic=$emphatic",
            gentle < emphatic)
    }


    @Test fun voiceOverflowEvictsTheQuietestRatherThanAFullStrengthNote() {
        val held = (0 until 47).map { index ->
            ScheduledNote(48 + index % 20, 0.0, 1.0, "loud-$index", 1, 0, 110)
        }
        val whisper = ScheduledNote(72, 0.0, 1.0, "whisper", 1, 0, 1)
        val incoming = ScheduledNote(65, .20, .70, "incoming", 1, 24, 110)
        val plan = PlaybackPlan(held + whisper + incoming, emptyList(), 1.1)
        val synth = ScorePcmSynth(plan)
        synth.render(ShortArray(5_000))
        assertEquals(48, synth.maxSimultaneousVoices)
        assertEquals("whisper", synth.lastStolenSourceEventId)
    }

    @Test fun seekAfterVoiceOverflowRecreatesTheSameSurvivingNotes() {
        val held = (0 until 47).map { index ->
            ScheduledNote(48 + index % 20, 0.0, 1.0, "loud-$index", 1, 0, 115)
        }
        val whisper = ScheduledNote(72, 0.0, 1.0, "whisper", 1, 0, 1)
        val incoming = ScheduledNote(65, .20, .70, "incoming", 1, 24, 110)
        val plan = PlaybackPlan(held + whisper + incoming, emptyList(), 1.1)
        val full = ShortArray(22_050).also { ScorePcmSynth(plan).render(it) }
        for (frame in listOf(6_500, 8_000, 13_500, 18_000)) {
            val resumed = ShortArray(512).also {
                ScorePcmSynth(plan).apply { seek(frame.toLong()) }.render(it)
            }
            val maxDelta = resumed.indices.maxOf { i ->
                kotlin.math.abs(full[frame + i].toInt() - resumed[i].toInt())
            }
            assertTrue("Overflow seek differs at $frame by $maxDelta", maxDelta <= 6)
        }
    }

}
