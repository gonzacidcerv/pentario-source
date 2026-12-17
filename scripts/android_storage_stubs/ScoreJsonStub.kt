package org.partituras.app.data

import org.partituras.core.ScoreDocument
import org.partituras.core.ScoreFactory

/** Test-only serialization adapter: actual production ScoreJson is left unchanged. */
internal object ScoreJson {
    fun encode(score: ScoreDocument): String = "SCORE|${score.id}|${score.title}"
    fun decode(raw: String): ScoreDocument {
        val parts = raw.split('|')
        require(parts.size == 3 && parts[0] == "SCORE" && parts[1].isNotBlank()) { "Invalid document" }
        var firstId = true
        return ScoreFactory.empty(title = parts[2], idFactory = {
            if (firstId) { firstId = false; parts[1] }
            else java.util.UUID.randomUUID().toString()
        })
    }
}
