#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
grep -q 'fun exportCompressed(score: ScoreDocument)' "$ROOT/core-score/src/main/kotlin/org/partituras/core/MusicXmlExporter.kt"
grep -q 'MusicXmlExporter.exportCompressed' "$ROOT/app/src/main/java/org/partituras/app/ScoreViewModel.kt"
grep -q 'CreateDocument("application/vnd.recordare.musicxml")' "$ROOT/app/src/main/java/org/partituras/app/ui/PartiturasApp.kt"
grep -q 'onExportMxl' "$ROOT/app/src/main/java/org/partituras/app/ui/MusicEditor.kt"
grep -q 'BoundedStreams.read(it, maxBytes.toInt())' "$ROOT/app/src/main/java/org/partituras/app/data/LocalScoresStore.kt"
[ "$(grep -c 'BoundedStreams.read(input,' "$ROOT/app/src/main/java/org/partituras/app/ScoreViewModel.kt")" -ge 4 ]
grep -q 'BoundedStreams.read(input, LibraryBackupArchive.MAX_ARCHIVE_BYTES)' "$ROOT/app/src/main/java/org/partituras/app/ScoreViewModel.kt"
echo 'MXL and bounded-input integration contract: OK'
