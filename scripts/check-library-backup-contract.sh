#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
vm="$ROOT/app/src/main/java/org/partituras/app/ScoreViewModel.kt"
ui="$ROOT/app/src/main/java/org/partituras/app/ui/PartiturasApp.kt"
store="$ROOT/app/src/main/java/org/partituras/app/data/LocalScoresStore.kt"
[ -f "$ROOT/core-score/src/main/kotlin/org/partituras/core/LibraryBackupArchive.kt" ]
[ -f "$ROOT/core-score/src/test/kotlin/org/partituras/core/LibraryBackupArchiveTest.kt" ]
grep -q 'fun exportLibraryBackup' "$vm"
grep -q 'fun importLibraryBackup' "$vm"
grep -q 'LibraryBackupArchive.unpack' "$vm"
grep -q 'store.contains' "$vm"
grep -q 'LibraryRestorePlanner.plan' "$vm"
test -f "$ROOT/core-score/src/test/kotlin/org/partituras/core/LibraryRestorePlannerTest.kt"
grep -q 'fun contains(id: String)' "$store"
grep -q 'val suffixes = listOf' "$store"
grep -q 'Guardar toda la biblioteca' "$ui"
grep -q 'Recuperar biblioteca desde ZIP' "$ui"
echo 'PENTARIO library backup/recovery integration contract: OK'
