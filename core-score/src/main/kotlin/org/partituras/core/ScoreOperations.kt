package org.partituras.core
import java.util.ArrayDeque

/** First real editing command: metadata rename, already used in Etapa 0 UI. */
interface ScoreCommand {
    fun apply(current: ScoreDocument): ScoreDocument
}

data class RenameScore(val newTitle: String, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument =
        current.copy(
            title = newTitle.trim().ifBlank { "Sin título" },
            modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs)
        )
}

/** Atomic in-memory history; later used for notes, key changes and one-shot transposition. */
class ScoreHistory(initial: ScoreDocument, private val maxUndo: Int = 100) {
    init {
        require(maxUndo >= 1)
        ScoreValidator.requireValid(initial)
    }
    private val before = ArrayDeque<ScoreDocument>()
    private val after = ArrayDeque<ScoreDocument>()
    var current: ScoreDocument = initial
        private set

    val canUndo: Boolean get() = before.isNotEmpty()
    val canRedo: Boolean get() = after.isNotEmpty()

    fun execute(command: ScoreCommand): ScoreDocument {
        val changed = command.apply(current)
        ScoreValidator.requireValid(changed)
        if (changed != current) {
            before.addLast(current)
            if (before.size > maxUndo) before.removeFirst()
            current = changed
            after.clear()
        }
        return current
    }

    fun undo(): ScoreDocument {
        if (canUndo) {
            after.addLast(current)
            current = before.removeLast()
        }
        return current
    }

    fun redo(): ScoreDocument {
        if (canRedo) {
            before.addLast(current)
            current = after.removeLast()
        }
        return current
    }
}

enum class TransposeDirection { UP, DOWN }
enum class TransposeUnit { TONES, SEMITONES }
enum class EnharmonicPreference { AUTOMATIC, SHARPS, FLATS }
sealed interface TransposeScope {
    data object EntireScore : TransposeScope
    data class Parts(val partIds: Set<String>) : TransposeScope
    data class Selection(val eventIds: Set<String>) : TransposeScope
}

/** Global and scoped transposition are implemented; diatonic interval mode remains future work. */
data class TransposeRequest(
    val direction: TransposeDirection,
    val unit: TransposeUnit,
    val amount: Int,
    val scope: TransposeScope = TransposeScope.EntireScore,
    val adjustKeySignatures: Boolean = true,
    val enharmonicPreference: EnharmonicPreference = EnharmonicPreference.AUTOMATIC,
    val explicitDestinationKey: KeySignature? = null
) {
    init { require(amount in 0..127) }
    val signedSemitones: Int get() = amount *
        (if (unit == TransposeUnit.TONES) 2 else 1) *
        (if (direction == TransposeDirection.UP) 1 else -1)
}
