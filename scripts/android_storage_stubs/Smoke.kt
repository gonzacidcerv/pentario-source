package org.partituras.app.data

import android.content.Context
import org.partituras.core.ScoreFactory
import java.io.File
import java.nio.file.Files

fun main() {
    val root = Files.createTempDirectory("pentario-store-").toFile()
    try {
        val store = LocalScoresStore(Context(root))
        val score = ScoreFactory.empty(title = "Inicial")
        val id = score.id
        val main = File(root, "scores/$id.score.json")
        val backup = File(root, "scores/$id.score.backup.json")
        store.save(score)
        check(main.isFile && backup.isFile) { "Missing primary or initial recovery snapshot" }
        check(store.scan().scores.single().title == "Inicial")

        store.save(score.copy(title = "Editada"))
        main.writeText("BROKEN")
        val recovered = store.scan()
        check(recovered.recoveredCount == 1 && recovered.unreadableCount == 0)
        check(recovered.scores.single().title == "Inicial") { "Recovery snapshot was overwritten by a rapid edit" }
        check(main.readText() == "BROKEN") { "Scan must not silently overwrite damaged source" }
        check(store.open(id).title == "Inicial")

        store.save(score.copy(title = "Recuperada"))
        check(store.open(id).title == "Recuperada")
        backup.setLastModified(System.currentTimeMillis() - 300_000L)
        store.save(score.copy(title = "Ultima"))
        main.writeText("BROKEN AGAIN")
        check(store.scan().scores.single().title == "Recuperada") { "Rolling snapshot not refreshed" }
        store.delete(id)
        check(!main.exists() && !backup.exists())
        check(store.scan().scores.isEmpty())

        // The v0.30 scan lost a score when only its valid .backup.json survived.
        val onlyBackup = ScoreFactory.empty(title = "Rescatable")
        store.save(onlyBackup)
        val missingPrimary = File(root, "scores/${onlyBackup.id}.score.json")
        val survivingBackup = File(root, "scores/${onlyBackup.id}.score.backup.json")
        check(missingPrimary.delete() && survivingBackup.isFile)
        val discovered = store.scan()
        check(discovered.recoveredCount == 1 && discovered.unreadableCount == 0)
        check(discovered.scores.single().title == "Rescatable")
        check(store.open(onlyBackup.id).title == "Rescatable")
        store.save(onlyBackup.copy(title = "Reeditada"))
        check(store.scan().scores.single().title == "Reeditada")
        store.delete(onlyBackup.id)
        check(store.scan().scores.isEmpty())

        val corrupt = ScoreFactory.empty(title = "Daniada")
        store.save(corrupt)
        val damagedMain = File(root, "scores/${corrupt.id}.score.json")
        val damagedBackup = File(root, "scores/${corrupt.id}.score.backup.json")
        damagedMain.writeText("INVALID")
        damagedBackup.writeText("INVALID")
        val unreadable = store.scan()
        check(unreadable.unreadableCount == 1 && unreadable.recoveredCount == 0)
        check(damagedMain.exists() && damagedBackup.exists()) { "Never delete unreadable user data" }

        val tooLong = "../" + corrupt.id
        check(runCatching { store.open(tooLong) }.isFailure)
        println("PENTARIO storage recovery stub integration: 16 scenarios PASS (NOT an Android SDK build)")
    } finally { root.deleteRecursively() }
}
