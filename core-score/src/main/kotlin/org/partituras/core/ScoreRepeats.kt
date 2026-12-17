package org.partituras.core

/** Measure-level repeat signs and volta brackets; no unstable event-ID references. */
data class RepeatMark(
    val repeatStart: Boolean = false,
    val repeatEnd: Boolean = false,
    val ending: Int? = null,
    val endingStart: Boolean = false,
    val endingEnd: Boolean = false
)

object ScoreRepeats {
    /** No nested, overlapping or unpaired repeats: fail rather than guess playback. */
    fun requireValid(repeats: List<RepeatSection>, measureCount: Int) {
        var previousEnd = 0
        for (r in repeats.sortedBy { it.startMeasure }) {
            require(r.startMeasure > previousEnd) { "Las repeticiones se solapan o están anidadas" }
            require(r.startMeasure in 1..measureCount && r.endMeasure in r.startMeasure..measureCount) {
                "Los signos de repetición están fuera de la partitura"
            }
            require((r.firstEndingStartMeasure == null) == (r.secondEndingEndMeasure == null)) {
                "Las casillas de 1.ª y 2.ª vez deben definirse juntas"
            }
            if (r.hasEndings) {
                val first = r.firstEndingStartMeasure!!
                val second = r.secondEndingEndMeasure!!
                require(first in r.startMeasure..r.endMeasure) {
                    "La primera casilla debe empezar dentro de la repetición"
                }
                require(r.endMeasure < second && second <= measureCount) {
                    "La segunda casilla debe empezar tras :| y acabar dentro de la partitura"
                }
            }
            previousEnd = r.lastMeasure
        }
    }

    /** Which visible signs are present in this written measure. */
    fun markAt(repeats: List<RepeatSection>, measure: Int): RepeatMark {
        val section = repeats.firstOrNull { measure in it.startMeasure..it.lastMeasure }
            ?: return RepeatMark()
        val first = section.firstEndingStartMeasure
        val ending = when {
            first != null && measure in first..section.endMeasure -> 1
            first != null && measure in (section.endMeasure + 1)..section.lastMeasure -> 2
            else -> null
        }
        return RepeatMark(
            repeatStart = measure == section.startMeasure,
            repeatEnd = measure == section.endMeasure,
            ending = ending,
            endingStart = (ending == 1 && measure == first) ||
                (ending == 2 && measure == section.endMeasure + 1),
            endingEnd = (ending == 1 && measure == section.endMeasure) ||
                (ending == 2 && measure == section.lastMeasure)
        )
    }

    /** Fully unfolded, finite performance order for audio and standard MIDI. */
    fun playOrder(score: ScoreDocument): List<Int> {
        val count = score.parts.maxOf { p -> p.staves.maxOf { it.measures.size } }
        requireValid(score.repeats, count)
        val order = ArrayList<Int>()
        var next = 1
        for (section in score.repeats.sortedBy { it.startMeasure }) {
            for (bar in next until section.startMeasure) order += bar
            for (bar in section.startMeasure..section.endMeasure) order += bar
            if (section.hasEndings) {
                for (bar in section.startMeasure until section.firstEndingStartMeasure!!) order += bar
                for (bar in section.endMeasure + 1..section.lastMeasure) order += bar
            } else {
                for (bar in section.startMeasure..section.endMeasure) order += bar
            }
            next = section.lastMeasure + 1
        }
        for (bar in next..count) order += bar
        require(order.size <= 20000) { "Demasiados compases tras desplegar las repeticiones" }
        return order
    }
}

/** Every repeat edit is one atomic undo/redo action; unchanged measures retain IDs. */
data class UpsertRepeat(
    val repeat: RepeatSection,
    val atEpochMs: Long,
    val replaceStartMeasure: Int? = null
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val updated = current.repeats.filterNot {
            it.startMeasure == (replaceStartMeasure ?: repeat.startMeasure)
        } + repeat
        val sorted = updated.sortedBy { it.startMeasure }
        ScoreRepeats.requireValid(sorted, current.parts.maxOf { p -> p.staves.maxOf { it.measures.size } })
        return current.copy(repeats = sorted,
            modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

data class RemoveRepeat(val startMeasure: Int, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        require(current.repeats.any { it.startMeasure == startMeasure }) { "Repetición inexistente" }
        return current.copy(repeats = current.repeats.filterNot { it.startMeasure == startMeasure },
            modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}
