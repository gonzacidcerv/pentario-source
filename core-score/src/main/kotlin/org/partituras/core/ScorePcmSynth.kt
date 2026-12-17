package org.partituras.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Streaming, fully offline PCM synthesizer. No audio files, SoundFonts, network or
 * per-frame trigonometry/allocation. Render small chunks on a worker thread and
 * send them to AudioTrack. The score/event model stays independent of Android.
 */
class ScorePcmSynth(
    private val plan: PlaybackPlan,
    val sampleRate: Int = 22_050,
    private val sampledBank: SampledPcmBank? = null
) {
    init { require(sampleRate in 16_000..48_000) }

    companion object {
        const val MAX_POLYPHONY = 48
        private const val TABLE_SIZE = 2048
        private const val OUTPUT_SCALE = 7_000.0
        // Below the knee the signal is passed through untouched. The old
        // rational soft-clipper compressed even a quiet solo instrument.
        private const val LIMITER_KNEE = 16_000.0
        private const val LIMITER_CEILING = 32_000.0
        // The discontinuity left by a stolen voice is compensated with a very
        // short decaying scalar, not another oscillator or a 49th active voice.
        private const val STEAL_FADE_SECONDS = 0.006

        // Conservative, fixed mix trims derived from the relative PCM levels of
        // equal-velocity middle-C notes. Keep the distinctive instrumental
        // envelopes: this is a level balance, not envelope normalization.
        // Precomputed once; no lookup table scanning or RMS work per sample.
        private val familyMixTrims = doubleArrayOf(
            1.12, // Piano: lighter early body
            0.98, // Bells
            0.89, // Organ: sustained and comparatively loud
            1.16, // Guitar: short plucked decay
            1.04, // Bass
            0.88, // Strings: sustained
            0.91, // Brass
            0.87, // Reed
            0.83, // Flute: strong fundamental
            0.93, // Synth
            1.16  // Percussive: short transient, not continuous sustain
        )

        // Small preset corrections are prepared once per voice; they keep the
        // louder new harmonics and longer cello/trombone attacks from causing
        // large perceived volume jumps when switching timbres.
        private val patchMixTrims = doubleArrayOf(
            1.00, // Piano
            1.10, // Bells
            0.97, // Organ
            1.10, // Guitar
            1.00, // Bass
            0.98, // Violin
            1.08, // Cello
            1.00, // Trumpet
            1.05, // Trombone
            1.00, // Sax
            1.08, // Clarinet
            1.00, // Flute
            1.00, // Synth
            1.00  // Percussive
        )

        // A chord should remain stronger than a single note, but feeding many
        // simultaneous full-strength voices into the output soft-clipper masks
        // their dynamics. Calculate a modest onset-only trim for 1..48 notes.
        // No gain pumping: the trim belongs to each voice for its whole life.
        private val onsetMixTrims = DoubleArray(MAX_POLYPHONY + 1) { count ->
            if (count < 2) 1.0 else 1.0 / (1.0 + 0.11 * kotlin.math.sqrt((count - 1).toDouble()))
        }

        /** Velocity shaping is prepared ONCE per scheduled note, never during
         * rendering. Piano/pianissimo is more differentiated; notes at and
         * above velocity 91 keep their original level to preserve headroom.
         * 91 is the existing neutral reference for the instrument mix trims.
         */
        internal fun expressiveVelocityGain(velocity: Int): Double {
            val v = velocity.coerceIn(1, 127)
            val brightness = (v / 91.0).coerceAtMost(1.0)
            return v / 91.0 * (0.65 + 0.35 * brightness)
        }

        // The richer partial banks are built once PER USED FAMILY, not for all GM
        // families at startup. Eight tables per family use about 64 KiB of PCM
        // lookup data (up to ~704 KiB if all eleven families are used).
        // Rendering still interpolates exactly ONE wavetable per active voice.
        private const val MAX_HARMONICS = 8
        private val sine = FloatArray(TABLE_SIZE + 1) { n ->
            sin(2.0 * PI * n / TABLE_SIZE).toFloat()
        }
        private val bankLock = Any()
        private val bank = arrayOfNulls<Array<FloatArray>>(TimbrePatch.entries.size)

        // One immutable envelope per family shared by all scheduled notes. Preparing
        // a score allocates no per-note patch or per-note envelope objects.
        // Short, bright initial spectrum followed by a calmer body at a
        // computed oscillator zero crossing. This adds NO extra oscillator and
        // still reads only one table per voice/frame. Organs and flutes keep
        // their steady spectrum. Seconds and partial reduction by family.
        private val spectralAttackSeconds = doubleArrayOf(
            .075, .105, 0.0, .055, .080, .145, .105, .130, 0.0, .095, .045
        )
        private val spectralBodyReductions = intArrayOf(
            2, 1, 0, 2, 1, 1, 1, 1, 0, 1, 2
        )

        // Plucked/struck instruments shed more upper partials after their
        // initial body has formed. Both changes happen at precomputed wave
        // zero crossings; no filter or additional oscillator runs per sample.
        private val spectralTailSeconds = doubleArrayOf(
            .28, .36, 0.0, .23, .32, 0.0, 0.0,
            0.0, 0.0, 0.0, 0.0, 0.0, 0.0, .16
        )
        private val spectralTailReductions = intArrayOf(
            2, 1, 0, 2, 1, 0, 0, 0, 0, 0, 0, 0, 0, 2
        )

        internal fun spectralTailOffset(
            patch: TimbrePatch, frequency: Double, sampleRate: Int,
            noteFrames: Long, firstOffset: Long, bodyPartials: Int
        ): Long {
            if (firstOffset == Long.MAX_VALUE ||
                spectralTailReductions[patch.ordinal] == 0 || bodyPartials <= 2)
                return Long.MAX_VALUE
            val earliest = maxOf(
                (spectralTailSeconds[patch.ordinal] * sampleRate).toLong(),
                firstOffset + 1L
            )
            if (earliest >= noteFrames) return Long.MAX_VALUE
            val cycles = ceil(earliest.toDouble() * frequency / sampleRate)
            val offset = ceil(cycles * sampleRate / frequency).toLong().coerceAtLeast(earliest)
            return if (offset > firstOffset && offset < noteFrames) offset else Long.MAX_VALUE
        }

        internal fun spectralHandoffOffset(
            family: TimbreFamily, frequency: Double, sampleRate: Int,
            noteFrames: Long, brightPartials: Int
        ): Long {
            if (brightPartials <= 4 || spectralBodyReductions[family.ordinal] == 0)
                return Long.MAX_VALUE
            val earliest = (spectralAttackSeconds[family.ordinal] * sampleRate).toLong()
                .coerceAtLeast(1L)
            if (earliest >= noteFrames) return Long.MAX_VALUE
            // Use the first wave cycle boundary after the attack time. Both
            // wavetables are zero at phase 0, so no abrupt sample-level jump.
            val cycles = ceil(earliest.toDouble() * frequency / sampleRate)
            val offset = ceil(cycles * sampleRate / frequency).toLong()
                .coerceAtLeast(earliest)
            return if (offset in 1 until noteFrames) offset else Long.MAX_VALUE
        }

        // A patch-specific envelope makes even two programs from the same GM
        // family behave differently. All envelope coefficients are calculated
        // ONCE at preparation; the real-time oscillator remains unchanged.
        // The array has exactly the order of TimbrePatch.entries.
        /** Higher plucked/struck notes naturally lose energy a little faster;
         * low notes retain more body. This multiplier is computed ONCE for each
         * note. Sustained strings, reeds, brass, flute and organ are unchanged.
         * Middle C (MIDI 60) remains the reference for the previous mix levels.
         */
        /** Bow and breath attacks become slightly slower at pianissimo and
         * more immediate at forte. The coefficient is prepared once per note,
         * preserving a single wave lookup and one envelope update per sample.
         * The reference velocity 90 retains the v0.47 attack shape.
         */
        internal fun attackVelocityFactor(patch: TimbrePatch, velocity: Int): Double =
            when (patch) {
                TimbrePatch.VIOLIN, TimbrePatch.CELLO,
                TimbrePatch.TRUMPET, TimbrePatch.TROMBONE,
                TimbrePatch.SAX, TimbrePatch.CLARINET, TimbrePatch.FLUTE ->
                    (1.0 + (velocity.coerceIn(1, 127) - 90) * .0045).coerceIn(.62, 1.20)
                else -> 1.0
            }

        internal fun registerDecayFactor(patch: TimbrePatch, midi: Int): Double {
            val perSemitone = when (patch) {
                TimbrePatch.PIANO -> .010
                TimbrePatch.BELLS -> .008
                TimbrePatch.GUITAR -> .009
                TimbrePatch.BASS -> .007
                TimbrePatch.PERCUSSIVE -> .009
                else -> 0.0
            }
            return (1.0 + (midi.coerceIn(0, 127) - 60) * perSemitone)
                .coerceIn(.75, 1.36)
        }

        private val envelopeShapes = arrayOf(
            EnvelopeShape(420.0, .095, 4.2, .62, .048),   // Piano
            EnvelopeShape(500.0, .035, 3.0, .80, .070),   // Bells
            EnvelopeShape(220.0, 0.0, .015, .015, .020),  // Organ
            EnvelopeShape(560.0, .060, 8.5, 2.7, .042),  // Guitar pluck
            EnvelopeShape(285.0, .080, 3.5, .82, .048),  // Bass
            EnvelopeShape(70.0, 0.0, .08, .08, .085),     // Violin
            EnvelopeShape(47.0, 0.0, .055, .05, .115),   // Cello: slower, darker bow
            EnvelopeShape(132.0, .035, 1.8, .12, .065),  // Trumpet
            EnvelopeShape(88.0, .085, .75, .10, .088),  // Trombone: rounder attack
            EnvelopeShape(148.0, .025, 1.2, .10, .055),  // Saxophone
            EnvelopeShape(97.0, .030, .55, .08, .077),  // Clarinet: gentle entry
            EnvelopeShape(80.0, 0.0, .10, .10, .065),     // Flute
            EnvelopeShape(175.0, .045, 1.8, .20, .045),  // Synth
            EnvelopeShape(750.0, .060, 9.0, 3.3, .035)  // Percussive
        )

        /** Each selectable instrument has a different spectrum. In v0.42 three
         * pairs of selectable instruments had identical PCM because they shared
         * their family's sole wavetable and envelope. No second oscillator is
         * required: all harmonics are rendered to the table ahead of playback.
         */
        private fun harmonicWeights(patch: TimbrePatch): FloatArray = when (patch) {
            TimbrePatch.PIANO -> floatArrayOf(1f, .43f, .22f, .12f, .07f, .043f, .025f, .012f)
            TimbrePatch.BELLS -> floatArrayOf(.62f, .15f, .07f, .54f, .11f, .36f, .055f, .21f)
            TimbrePatch.ORGAN -> floatArrayOf(1f, .70f, .32f, .43f, .22f, .20f, .12f, .09f)
            TimbrePatch.GUITAR -> floatArrayOf(1f, .34f, .17f, .065f, .04f, .020f, .012f, .006f)
            TimbrePatch.BASS -> floatArrayOf(1f, .37f, .13f, .085f, .043f, .022f, .01f, .006f)
            TimbrePatch.VIOLIN -> floatArrayOf(.88f, .74f, .54f, .40f, .32f, .26f, .21f, .16f)
            TimbrePatch.CELLO -> floatArrayOf(1f, .29f, .27f, .14f, .105f, .068f, .043f, .033f)
            TimbrePatch.TRUMPET -> floatArrayOf(.78f, .77f, .60f, .47f, .34f, .26f, .19f, .14f)
            TimbrePatch.TROMBONE -> floatArrayOf(1f, .54f, .33f, .17f, .12f, .065f, .045f, .026f)
            TimbrePatch.SAX -> floatArrayOf(.85f, .47f, .64f, .26f, .42f, .17f, .26f, .10f)
            TimbrePatch.CLARINET -> floatArrayOf(1f, .025f, .72f, .014f, .37f, .010f, .18f, .008f)
            TimbrePatch.FLUTE -> floatArrayOf(1f, .045f, .014f, .006f, .003f, .002f, .001f, .001f)
            TimbrePatch.SYNTH -> floatArrayOf(.78f, .65f, .52f, .41f, .33f, .27f, .23f, .20f)
            TimbrePatch.PERCUSSIVE -> floatArrayOf(1f, .29f, .23f, .16f, .10f, .07f, .044f, .025f)
        }

        private fun tablesFor(patch: TimbrePatch): Array<FloatArray> = synchronized(bankLock) {
            bank[patch.ordinal] ?: run {
                val weights = harmonicWeights(patch)
                Array(MAX_HARMONICS) { upperIndex ->
                    val harmonics = upperIndex + 1
                    var extra = 0.0
                    for (h in 1 until harmonics) extra += abs(weights[h].toDouble())
                    val normalization = 1.0 + extra * 0.22
                    FloatArray(TABLE_SIZE + 1) { n ->
                        var sample = 0.0
                        for (h in 1..harmonics) {
                            // Integer multiples of the shared sinusoid, generated
                            // without thousands of trigonometric evaluations.
                            sample += weights[h - 1] * sine[(n * h) and (TABLE_SIZE - 1)]
                        }
                        (sample / normalization).toFloat()
                    }.also { it[TABLE_SIZE] = it[0] }
                }.also { bank[patch.ordinal] = it }
            }
        }

        /** Keep overtones below 45% of sample rate to avoid folded harmonics;
         * low MIDI velocities use a softer spectrum. Both choices are made once
         * per note, never during the real-time render loop.
         */
        internal fun harmonicLimit(frequency: Double, velocity: Int, sampleRate: Int): Int {
            require(frequency > 0.0 && frequency.isFinite())
            val frequencyLimit = (sampleRate * 0.45 / frequency).toInt().coerceIn(1, MAX_HARMONICS)
            // Seven gradual brightness steps avoid the old abrupt jumps
            // (3 -> 5 partials at velocity 50, 5 -> 8 at velocity 85).
            // Everything is chosen once at note preparation; still only one
            // harmonic table lookup/interpolation per voice per sample.
            val expressiveLimit = when {
                velocity < 20 -> 2
                velocity < 40 -> 3
                velocity < 55 -> 4
                velocity < 72 -> 5
                velocity < 78 -> 6
                velocity < 85 -> 7
                else -> MAX_HARMONICS
            }
            return min(frequencyLimit, expressiveLimit)
        }

        /** Smooth one-sided peak limiter, exactly linear below the knee.
         * The derivative is continuous at the knee (unity both sides).
         * It prevents hard PCM clipping without suppressing a quiet solo.
         */
        internal fun transparentPeakLimit(input: Double): Double {
            val magnitude = abs(input)
            if (magnitude <= LIMITER_KNEE) return input
            val headroom = LIMITER_CEILING - LIMITER_KNEE
            val excess = magnitude - LIMITER_KNEE
            val output = LIMITER_KNEE + headroom * excess / (headroom + excess)
            return if (input < 0.0) -output else output
        }

        private fun wave(table: FloatArray, position: Double): Double {
            val i = position.toInt().coerceIn(0, TABLE_SIZE - 1)
            val delta = position - i
            return table[i] * (1.0 - delta) + table[i + 1] * delta
        }
    }

    /** Envelope is selected once per instrument patch; no envelope allocations,
     * exponentials or new wavetable reads happen inside the PCM sample loop.
     * The short first decay gives plucked/struck sounds an initial transient, while
     * organ and wind retain a more stable sustain. All times are in seconds.
     */
    private data class EnvelopeShape(
        val attackPerSecond: Double,
        val initialDecaySeconds: Double,
        val initialDecayPerSecond: Double,
        val sustainDecayPerSecond: Double,
        val releaseSeconds: Double
    )

    private fun envelope(patch: TimbrePatch): EnvelopeShape =
        envelopeShapes[patch.ordinal]

    private class Voice(
        val sourceEventId: String,
        val start: Long, val end: Long, private val brightTable: FloatArray,
        private val bodyTable: FloatArray, private val tailTable: FloatArray,
        val handoffFrame: Long, val tailFrame: Long,
        val gain: Double, val step: Double,
        val attackCoefficient: Double,
        private val initialDecayMultiplier: Double,
        private val sustainDecayMultiplier: Double,
        private val decaySwitchSample: Long,
        private val releaseStartSample: Long,
        private val releaseInverseFrames: Double,
        private val recorded: SampledPcmBank.NoteSample?,
        private val recordedStep: Double
    ) {
        var phase = 0.0
        private var recordedPosition = 0.0
        private var currentTable = brightTable
        var attack = 0.0
        var decay = 1.0
        private var activeDecayMultiplier = initialDecayMultiplier

        fun seek(sample: Long) {
            val elapsed = (sample - start).coerceAtLeast(0L)
            phase = (elapsed.toDouble() * step) % TABLE_SIZE
            recordedPosition = recorded?.positionFor(elapsed.toDouble() * recordedStep) ?: 0.0
            currentTable = when {
                sample >= tailFrame -> tailTable
                sample >= handoffFrame -> bodyTable
                else -> brightTable
            }
            if (elapsed == 0L) {
                attack = 0.0
                decay = 1.0
            } else {
                // Restore the exact two-stage envelope when playback resumes
                // in the middle of a note, including after the transient.
                val earlyFrames = min(elapsed, decaySwitchSample - start)
                attack = 1.0 - (1.0 - attackCoefficient).pow(elapsed.toDouble())
                decay = initialDecayMultiplier.pow(earlyFrames.toDouble()) *
                    sustainDecayMultiplier.pow((elapsed - earlyFrames).toDouble())
            }
            activeDecayMultiplier = if (sample < decaySwitchSample)
                initialDecayMultiplier else sustainDecayMultiplier
        }

        fun enterBodySpectrum() { currentTable = bodyTable }
        fun enterTailSpectrum() { currentTable = tailTable }

        /** Quietest-envelope victim selection at voice overflow. Only called
         * when a new onset pushes past the 48-voice ceiling, NOT per sample.
         * Phase is deliberately omitted: a loud note at a zero crossing must
         * not be mistaken for an inaudible note.
         */
        fun envelopeLevel(sample: Long): Double {
            val release = if (sample >= releaseStartSample)
                (end - sample - 1L).toDouble().coerceAtLeast(0.0) * releaseInverseFrames
                else 1.0
            return gain * attack * decay * release
        }

        fun next(sample: Long): Double {
            val release = if (sample >= releaseStartSample)
                (end - sample - 1L).toDouble() * releaseInverseFrames else 1.0
            val tone = if (recorded == null) {
                val value = wave(currentTable, phase)
                phase += step
                if (phase >= TABLE_SIZE) phase -= TABLE_SIZE
                value
            } else {
                val value = recorded.read(recordedPosition)
                recordedPosition += recordedStep
                if (recorded.loopBlendFrames > 0) {
                    if (recordedPosition >= recorded.loopEnd)
                        recordedPosition = recorded.loopResume + (recordedPosition - recorded.loopEnd)
                } else if (recordedPosition >= recorded.frameCount) {
                    recordedPosition = recorded.frameCount.toDouble()
                }
                value
            }
            val value = tone * gain * attack * decay * release
            attack += (1.0 - attack) * attackCoefficient
            // The new decay rate applies to the interval *after* the switch
            // sample. This matches the exponent reconstructed by seek().
            if (sample >= decaySwitchSample) activeDecayMultiplier = sustainDecayMultiplier
            decay *= activeDecayMultiplier
            return value
        }
    }

    private class Click(val start: Long, val end: Long, val gain: Double,
                        val step: Double, val decayMultiplier: Double,
                        private val releaseStartSample: Long,
                        private val releaseInverseFrames: Double) {
        var phase = 0.0
        var envelope = 1.0
        fun seek(frame: Long) {
            val offset = (frame - start).coerceAtLeast(0)
            phase = (offset.toDouble() * step) % TABLE_SIZE
            envelope = decayMultiplier.pow(offset.toDouble())
        }
        fun next(frame: Long): Double {
            val tone = wave(sine, phase)
            phase += step
            if (phase >= TABLE_SIZE) phase -= TABLE_SIZE
            // A 3 ms taper ensures the 55 ms metronome tick ends at zero,
            // even though its exponential decay has not fully disappeared.
            val release = if (frame >= releaseStartSample)
                (end - frame - 1L).toDouble() * releaseInverseFrames else 1.0
            val sample = tone * envelope * gain * release
            envelope *= decayMultiplier
            return sample
        }
    }

    /** Prepare voice gains before starting the audio thread. Neither family
     * balancing nor chord-headroom accounting runs in the per-sample loop.
     * Notes quantized to the same PCM onset are treated as one chord, even if
     * their floating-point start times differ slightly.
     */
    private val scheduled: List<Voice> = run {
        val sorted = plan.notes.sortedBy { (it.startSeconds * sampleRate).toLong() }
        val prepared = ArrayList<Voice>(sorted.size)
        var index = 0
        while (index < sorted.size) {
            val onset = (sorted[index].startSeconds * sampleRate).toLong()
            var next = index + 1
            while (next < sorted.size && (sorted[next].startSeconds * sampleRate).toLong() == onset) next++
            // More than 48 voices cannot play simultaneously; do not lower
            // the surviving voices for notes already beyond that ceiling.
            val chordTrim = onsetMixTrims[(next - index).coerceAtMost(MAX_POLYPHONY)]
            while (index < next) {
                prepared += prepareVoice(sorted[index], chordTrim)
                index++
            }
        }
        prepared
    }

    private fun prepareVoice(p: ScheduledNote, chordTrim: Double): Voice {
        val frequency = 440.0 * 2.0.pow((p.midi - 69) / 12.0)
        val patch = InstrumentTimbres.patch(p.gmProgramZeroBased)
        val family = patch.family
        val harmonicCount = harmonicLimit(frequency, p.velocity, sampleRate)
        val shape = envelope(patch)
        val registerDecay = registerDecayFactor(patch, p.midi)
        val start = (p.startSeconds * sampleRate).toLong()
        val end = ((p.startSeconds + p.durationSeconds) * sampleRate).toLong()
        val noteFrames = (end - start).coerceAtLeast(1L)
        val initialFrames = (shape.initialDecaySeconds * sampleRate).toLong()
            .coerceIn(0L, noteFrames)
        // Bound release to one third of the actual note duration; otherwise
        // short staccato notes would lose most of their audible attack.
        val releaseFrames = min(
            (shape.releaseSeconds * sampleRate).toLong().coerceAtLeast(1L),
            (noteFrames / 3).coerceAtLeast(1L)
        )
        // The body and tail may NEVER exceed the antialias/velocity limit of
        // the bright table, including in the extreme upper register.
        val bodyCount = (harmonicCount - spectralBodyReductions[family.ordinal]).coerceAtLeast(1)
        val handoffOffset = spectralHandoffOffset(family, frequency, sampleRate, noteFrames, harmonicCount)
        val tailOffset = spectralTailOffset(patch, frequency, sampleRate, noteFrames,
            handoffOffset, bodyCount)
        val tailCount = (bodyCount - spectralTailReductions[patch.ordinal]).coerceAtLeast(1)
        // The sampled path uses recorded PCM and can fall back to precomputed
        // waveforms for any missing or corrupt patch. No additional oscillator.
        val recorded = sampledBank?.select(patch, p.midi, p.velocity)
        val familyTables = if (recorded == null) tablesFor(patch) else null
        return Voice(
            sourceEventId = p.sourceEventId,
            start = start,
            end = end,
            brightTable = familyTables?.get(harmonicCount - 1) ?: sine,
            bodyTable = familyTables?.get(bodyCount - 1) ?: sine,
            tailTable = familyTables?.get(tailCount - 1) ?: sine,
            handoffFrame = if (recorded != null || handoffOffset == Long.MAX_VALUE) Long.MAX_VALUE else start + handoffOffset,
            tailFrame = if (recorded != null || tailOffset == Long.MAX_VALUE) Long.MAX_VALUE else start + tailOffset,
            gain = expressiveVelocityGain(p.velocity) * familyMixTrims[family.ordinal] *
                patchMixTrims[patch.ordinal] * chordTrim,
            step = frequency * TABLE_SIZE / sampleRate,
            attackCoefficient = 1.0 - exp(-shape.attackPerSecond *
                attackVelocityFactor(patch, p.velocity) / sampleRate),
            initialDecayMultiplier = exp(-shape.initialDecayPerSecond * registerDecay / sampleRate),
            sustainDecayMultiplier = exp(-shape.sustainDecayPerSecond * registerDecay / sampleRate),
            decaySwitchSample = start + initialFrames,
            releaseStartSample = end - releaseFrames,
            // Release starts at 1.0 and reaches EXACTLY zero on the last
            // sample. A one-frame note cannot have a nonzero final sample.
            releaseInverseFrames = if (releaseFrames > 1L) 1.0 / (releaseFrames - 1L) else 0.0,
            recorded = recorded,
            recordedStep = if (recorded == null) 0.0 else
                sampledBank!!.sampleRate.toDouble() / sampleRate *
                2.0.pow((p.midi - recorded.rootMidi) / 12.0)
        )
    }
    // v0.48: TWO possible spectral changes per struck note, both dispatched by
    // a global event cursor (not one test for every voice on every sample).
    private data class SpectrumEvent(val frame: Long, val voice: Voice, val isTail: Boolean) {
        fun apply() {
            if (isTail) voice.enterTailSpectrum() else voice.enterBodySpectrum()
        }
    }
    private val handoffs: List<SpectrumEvent> = buildList {
        for (voice in scheduled) {
            if (voice.handoffFrame != Long.MAX_VALUE)
                add(SpectrumEvent(voice.handoffFrame, voice, false))
            if (voice.tailFrame != Long.MAX_VALUE)
                add(SpectrumEvent(voice.tailFrame, voice, true))
        }
    }.sortedBy { it.frame }

    private val scheduledClicks: List<Click> = plan.clicks.map { p ->
        val frequency = if (p.accent) 1450.0 else 1000.0
        val start = (p.startSeconds * sampleRate).toLong()
        val end = ((p.startSeconds + 0.055) * sampleRate).toLong()
        val releaseFrames = min((sampleRate * 0.003).toLong(), end - start)
            .coerceAtLeast(1L)
        Click(
            start = start,
            end = end,
            gain = if (p.accent) 0.44 else 0.26,
            step = frequency * TABLE_SIZE / sampleRate,
            decayMultiplier = exp(-78.0 / sampleRate),
            releaseStartSample = end - releaseFrames,
            releaseInverseFrames = if (releaseFrames > 1L) 1.0 / (releaseFrames - 1L) else 0.0
        )
    }.sortedBy { it.start }

    private var nextNote = 0
    private var nextHandoff = 0
    private var nextClick = 0
    private var cursor = 0L
    private val voices = ArrayList<Voice>(MAX_POLYPHONY)
    // Avoid scanning up to 48 active voices on EVERY PCM frame just to check
    // whether one of them has ended. Recompute the minimum only when due.
    // A stolen voice may leave an unnecessarily early timestamp: that causes
    // at most one extra scan, never a missed note-off.
    private var nextVoiceEnd = Long.MAX_VALUE
    private val clicks = ArrayList<Click>(4)
    // Same deadline optimisation for metronome events: while a tick plays,
    // only check actual click expiry on its last PCM frame, never at every
    // frame. Notes and click oscillator mixing remain unchanged.
    private var nextClickEnd = Long.MAX_VALUE
    // One scalar correction for all simultaneous voice steals: at the instant
    // of eviction it replaces the removed oscillator sample; the residual
    // vanishes over ~6 ms. Zero extra voices, tables, allocations or filters.
    private val stealFadeFrames = (sampleRate * STEAL_FADE_SECONDS).toInt().coerceAtLeast(1)
    private val stealFadeMultiplier = exp(-7.0 / stealFadeFrames)
    private var stealResidual = 0.0
    private var stealFadeRemaining = 0
    var maxSimultaneousVoices: Int = 0
        private set
    internal var lastStolenSourceEventId: String? = null
        private set
    val endSample: Long = (plan.totalSeconds * sampleRate).toLong()

    private fun quietestVoiceIndex(active: List<Voice>, sample: Long): Int {
        var selected = 0
        var lowest = active[0].envelopeLevel(sample)
        for (index in 1 until active.size) {
            val level = active[index].envelopeLevel(sample)
            if (level < lowest) { lowest = level; selected = index }
        }
        return selected
    }

    /** Arbitrary seek, including anacrusis, repeat bars and resumed playback. */
    fun seek(sample: Long) {
        require(sample >= 0)
        cursor = sample
        voices.clear()
        clicks.clear()
        // Seeking starts a fresh stream; do not carry the correction left by
        // a voice stolen before the seek target.
        stealResidual = 0.0
        stealFadeRemaining = 0
        nextNote = 0
        lastStolenSourceEventId = null
        // Recreate note admission/stealing in chronological order, including
        // notes that finished BEFORE the target. Otherwise a direct seek into
        // an overflowing chord could select different survivors from playback.
        val admitted = ArrayList<Voice>(MAX_POLYPHONY)
        var lastReconstructedAt = Long.MIN_VALUE
        while (nextNote < scheduled.size && scheduled[nextNote].start <= sample) {
            val voice = scheduled[nextNote++]
            val onset = voice.start
            var j = admitted.lastIndex
            while (j >= 0) {
                if (admitted[j].end <= onset) admitted.removeAt(j)
                j--
            }
            if (voice.end > onset) {
                voice.seek(onset)
                if (admitted.size >= MAX_POLYPHONY) {
                    // Seek/restore is rare compared with sample rendering; we
                    // calculate the envelope at that historical onset once.
                    if (lastReconstructedAt != onset) {
                        for (prior in admitted) prior.seek(onset)
                        lastReconstructedAt = onset
                    }
                    admitted.removeAt(quietestVoiceIndex(admitted, onset))
                }
                admitted += voice
            }
        }
        for (voice in admitted) {
            if (voice.end > sample) {
                voice.seek(sample)
                voices += voice
            }
        }
        nextHandoff = 0
        while (nextHandoff < handoffs.size && handoffs[nextHandoff].frame <= sample) nextHandoff++
        nextClick = 0
        while (nextClick < scheduledClicks.size && scheduledClicks[nextClick].start <= sample) {
            val click = scheduledClicks[nextClick++]
            if (click.end > sample) { click.seek(sample); clicks += click }
        }
        nextVoiceEnd = voices.minOfOrNull { it.end } ?: Long.MAX_VALUE
        nextClickEnd = clicks.minOfOrNull { it.end } ?: Long.MAX_VALUE
        maxSimultaneousVoices = maxOf(maxSimultaneousVoices, voices.size)
    }

    /** No new objects or expensive transcendental functions in the note sample loop. */
    fun render(output: ShortArray, count: Int = output.size, gain: Float = 1f) {
        require(count in 0..output.size)
        val normalizedGain = gain.coerceIn(0f, 1f).toDouble()
        for (i in 0 until count) {
            // Release completed voices BEFORE admitting new onsets. Most PCM
            // samples cannot be an expiry boundary: skip the 48-voice scan.
            var j: Int
            if (cursor >= nextVoiceEnd) {
                var upcomingEnd = Long.MAX_VALUE
                j = voices.lastIndex
                while (j >= 0) {
                    val end = voices[j].end
                    if (end <= cursor) voices.removeAt(j)
                    else if (end < upcomingEnd) upcomingEnd = end
                    j--
                }
                nextVoiceEnd = upcomingEnd
            }
            while (nextNote < scheduled.size && scheduled[nextNote].start <= cursor) {
                val voice = scheduled[nextNote++]
                if (voice.end > cursor) {
                    voice.seek(cursor)
                    if (voices.size >= MAX_POLYPHONY) {
                        val evicted = voices.removeAt(quietestVoiceIndex(voices, cursor))
                        lastStolenSourceEventId = evicted.sourceEventId
                        // The predicted current sample exactly replaces the
                        // abruptly removed voice at the boundary. Its short
                        // scalar tail fades out without rendering extra voices.
                        stealResidual += evicted.next(cursor)
                        stealFadeRemaining = stealFadeFrames
                    }
                    voices += voice
                    if (voice.end < nextVoiceEnd) nextVoiceEnd = voice.end
                }
            }
            // Transition patch spectrum only when a global event is due.
            // Voices already expelled or finished may also receive the event;
            // that is harmless, and seek() always restores the right table.
            while (nextHandoff < handoffs.size && handoffs[nextHandoff].frame <= cursor) {
                handoffs[nextHandoff++].apply()
            }
            maxSimultaneousVoices = maxOf(maxSimultaneousVoices, voices.size)
            // Clicks normally have no expiry at this frame. When the nearest
            // expiry arrives, prune completed ones before admitting onsets.
            if (cursor >= nextClickEnd) {
                var upcomingClickEnd = Long.MAX_VALUE
                j = clicks.lastIndex
                while (j >= 0) {
                    val end = clicks[j].end
                    if (end <= cursor) clicks.removeAt(j)
                    else if (end < upcomingClickEnd) upcomingClickEnd = end
                    j--
                }
                nextClickEnd = upcomingClickEnd
            }
            while (nextClick < scheduledClicks.size && scheduledClicks[nextClick].start <= cursor) {
                val click = scheduledClicks[nextClick++]
                if (click.end > cursor) {
                    click.seek(cursor)
                    clicks += click
                    if (click.end < nextClickEnd) nextClickEnd = click.end
                }
            }
            var mixed = 0.0
            j = 0
            while (j < voices.size) { mixed += voices[j].next(cursor); j++ }
            j = 0
            while (j < clicks.size) { mixed += clicks[j].next(cursor); j++ }
            if (stealFadeRemaining > 0) {
                mixed += stealResidual
                stealResidual *= stealFadeMultiplier
                stealFadeRemaining--
                if (stealFadeRemaining == 0) stealResidual = 0.0
            }
            val linear = mixed * OUTPUT_SCALE * normalizedGain
            // Preserve a solo instrument's full linear dynamics; compress only
            // loud peaks (dense chords) with a smooth, bounded soft knee.
            val limited = transparentPeakLimit(linear)
            output[i] = limited.toInt().coerceIn(-32_767, 32_767).toShort()
            cursor++
        }
    }
}
