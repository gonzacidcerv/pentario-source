package org.partituras.core

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.math.BigDecimal
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Conservative MusicXML partwise reader: preserves supported music and refuses
 * constructs that would silently alter pitches, rhythm or playback.
 * No Android APIs, remote entities, network access or file extraction.
 */
data class MusicXmlPreview(
    val recommendedTitle: String,
    val partCount: Int,
    val staffCount: Int,
    val measureCount: Int,
    val noteCount: Int,
    val initialMeter: Meter,
    val initialKey: KeySignature,
    val initialBpm: Int,
    val warnings: List<String>
)

data class MusicXmlImportResult(val score: ScoreDocument, val warnings: List<String>) {
    fun preview(): MusicXmlPreview {
        val notes = score.parts.sumOf { p -> p.staves.sumOf { s -> s.measures.sumOf { m ->
            m.voices.sumOf { v -> v.events.sumOf { event ->
                if (event is ScoreEvent.Note) event.pitches.size else 0
            } }
        } } }
        return MusicXmlPreview(
            recommendedTitle = score.title,
            partCount = score.parts.size,
            staffCount = score.parts.sumOf { it.staves.size },
            measureCount = score.parts.maxOf { p -> p.staves.maxOf { it.measures.size } },
            noteCount = notes,
            initialMeter = score.initialMeter,
            initialKey = score.initialKey,
            initialBpm = score.initialTempoBpm,
            warnings = warnings
        )
    }
}

object MusicXmlImporter {
    const val MAX_FILE_BYTES = 10 * 1024 * 1024
    private const val MAX_XML_BYTES = 8 * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 128
    private const val MAX_MEASURES = 512
    private const val MAX_NOTES = 30_000

    private data class PartDefinition(val id: String, val name: String, val instrument: InstrumentAssignment?)
    private data class VoiceKey(val staff: Int, val label: String)
    private data class XmlRepeatMarks(
        val begin: Boolean = false, val end: Boolean = false,
        val firstBegin: Boolean = false, val firstEnd: Boolean = false,
        val secondBegin: Boolean = false, val secondEnd: Boolean = false
    )
    private data class PendingVolta(val start: Int, val end: Int, val firstStart: Int)

    /** The input bytes may be raw .musicxml/.xml or compressed .mxl. */
    fun import(
        bytes: ByteArray, fileName: String = "partitura.musicxml",
        nowMs: Long = System.currentTimeMillis(),
        idFactory: () -> String = { UUID.randomUUID().toString() }
    ): MusicXmlImportResult {
        require(bytes.isNotEmpty() && bytes.size <= MAX_FILE_BYTES) { "El MusicXML está vacío o supera 10 MB" }
        val warnings = linkedSetOf<String>()
        val rawXml = if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4b.toByte()) {
            extractMxl(bytes)
        } else {
            require(!fileName.lowercase().endsWith(".mxl")) { "El archivo .mxl no es un ZIP válido" }
            bytes
        }
        require(rawXml.size <= MAX_XML_BYTES) { "El MusicXML descomprimido supera 8 MB" }
        val xml = secureParse(rawXml)
        val root = xml.documentElement
        require(root.tagName == "score-partwise") {
            if (root.tagName == "score-timewise") "MusicXML timewise aún no está admitido; exporta como partwise"
            else "No es un MusicXML partwise válido"
        }
        val names = root.child("part-list")?.children("score-part").orEmpty().map { entry ->
            val id = entry.getAttribute("id").trim()
            require(id.isNotBlank()) { "Hay una parte sin identificador" }
            val name = entry.childText("part-name")?.trim().orEmpty().ifBlank { "Parte" }
            val midi = entry.child("midi-instrument")?.childText("midi-program")?.trim()?.toIntOrNull()
            if (midi != null) require(midi in 1..128) { "Programa MIDI fuera de rango" }
            val instrumentName = entry.child("score-instrument")?.childText("instrument-name")?.trim()
            PartDefinition(id, name, if (!instrumentName.isNullOrBlank() || midi != null)
                InstrumentAssignment(instrumentName?.takeIf { it.isNotBlank() } ?: name, midi?.minus(1)) else null)
        }
        require(names.isNotEmpty() && names.size <= 32 && names.map { it.id }.distinct().size == names.size) {
            "La lista de partes no es válida (máximo 32)"
        }
        val partElements = root.children("part").associateBy { it.getAttribute("id") }
        require(partElements.size == names.size && names.all { it.id in partElements }) {
            "Las partes musicales no coinciden con la lista de instrumentos"
        }
        val title = root.childText("movement-title")?.takeIf { it.isNotBlank() }
            ?: root.child("work")?.childText("work-title")?.takeIf { it.isNotBlank() }
            ?: fileName.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Partitura importada" }
        val composer = root.child("identification")?.children("creator")
            ?.firstOrNull { it.getAttribute("type") == "composer" }?.textContent?.trim()?.takeIf { it.isNotBlank() }

        val meterDefs = linkedMapOf<Int, Meter>()
        val keyDefs = linkedMapOf<Int, KeySignature>()
        val tempoDefs = linkedMapOf<Int, Int>()
        val repeatByPart = mutableListOf<Map<Int, XmlRepeatMarks>>()
        val pickupCandidates = mutableListOf<Fraction>()
        val pickupFlags = mutableListOf<Boolean>()
        val parts = names.map { def ->
            val element = partElements.getValue(def.id)
            val measures = element.children("measure")
            require(measures.isNotEmpty() && measures.size <= MAX_MEASURES) { "Una parte no tiene compases válidos (máximo 512)" }
            val staffCount = inferStaffCount(measures)
            require(staffCount in 1..4) { "PENTARIO admite entre 1 y 4 pentagramas por parte" }
            val clefs = MutableList(staffCount) { Clef.TREBLE }
            val initialClefs = MutableList(staffCount) { Clef.TREBLE }
            val clefChanges = MutableList(staffCount) { mutableListOf<StaffClefChange>() }
            val marks = mutableMapOf<Int, XmlRepeatMarks>()
            pickupFlags += measures.first().getAttribute("implicit").equals("yes", ignoreCase = true)
            var divisions = 0
            var transposition = def.instrument?.transposition ?: InstrumentTransposition()
            var previousTranspose: Int? = null
            val voiceIds = MutableList(staffCount) { linkedMapOf<String, Int>() }
            val staffMeasures = MutableList(staffCount) { mutableListOf<Measure>() }
            var eventCount = 0
            measures.forEachIndexed { index, measureElement ->
                val measureNumber = index + 1
                val implicitPickup = measureElement.getAttribute("implicit").equals("yes", ignoreCase = true)
                require(!implicitPickup || index == 0) {
                    "Los compases implícitos intermedios aún no están admitidos"
                }
                var cursor = Fraction.ZERO
                val eventMaps = MutableList(staffCount) { linkedMapOf<Int, MutableList<ScoreEvent>>() }
                val latest = mutableMapOf<VoiceKey, Pair<Int, ScoreEvent.Note>>()
                val pendingDynamics = mutableMapOf<Triple<Int, String, Fraction>, DynamicMark>()
                var seenSound = false
                for (item in measureElement.directChildren()) {
                    when (item.tagName) {
                        "attributes" -> {
                            require(cursor == Fraction.ZERO) { "Cambios de atributos dentro del compás $measureNumber no admitidos" }
                            item.childText("divisions")?.let {
                                divisions = it.trim().toIntOrNull() ?: error("Divisions no válido")
                                require(divisions in 1..2_000_000) { "Divisions fuera de rango" }
                            }
                            item.child("time")?.let { time ->
                                require(time.child("senza-misura") == null) { "Compás sin métrica aún no admitido" }
                                val beats = time.childText("beats")?.trim()?.toIntOrNull()
                                    ?: error("Numerador del compás no válido")
                                val beatType = time.childText("beat-type")?.trim()?.toIntOrNull()
                                    ?: error("Denominador del compás no válido")
                                setConsistent(meterDefs, measureNumber, Meter(beats, beatType), "compás")
                            }
                            item.child("key")?.let { key ->
                                val fifths = key.childText("fifths")?.trim()?.toIntOrNull()
                                    ?: error("Armadura de clave no válida")
                                val mode = when (key.childText("mode")?.trim()?.lowercase()) {
                                    "minor" -> Mode.MINOR
                                    null, "major", "" -> Mode.MAJOR
                                    else -> error("Modo de armadura todavía no admitido")
                                }
                                setConsistent(keyDefs, measureNumber, KeySignature(fifths, mode), "armadura")
                            }
                            item.children("clef").forEach { clef ->
                                val indexStaff = clef.getAttribute("number").ifBlank { "1" }.toIntOrNull()
                                    ?: error("Número de clave inválido")
                                require(indexStaff in 1..staffCount) { "Clave fuera de los pentagramas declarados" }
                                val parsed = when (clef.childText("sign")?.trim()) {
                                    "G" -> Clef.TREBLE
                                    "F" -> Clef.BASS
                                    "C" -> Clef.ALTO
                                    else -> error("Clave musical no admitida (solo Sol, Fa o Do)")
                                }
                                require(clef.childText("line")?.trim() == when (parsed) {
                                    Clef.TREBLE -> "2"; Clef.BASS -> "4"; Clef.ALTO -> "3"
                                }) { "Posición de clave aún no admitida" }
                                if (index > 0 && clefs[indexStaff - 1] != parsed) {
                                    // A change at the beginning of a measure, not in its middle.
                                    require(clefChanges[indexStaff - 1].none { it.measureNumber == measureNumber }) {
                                        "Cambio de clave duplicado en el compás $measureNumber"
                                    }
                                    clefChanges[indexStaff - 1] += StaffClefChange(measureNumber, parsed)
                                }
                                clefs[indexStaff - 1] = parsed
                                if (index == 0) initialClefs[indexStaff - 1] = parsed
                            }
                            require(item.child("measure-style")?.child("multiple-rest") == null) {
                                "Silencios multicompás aún no admitidos"
                            }
                            item.child("transpose")?.let { trans ->
                                require(index == 0 || previousTranspose != null) {
                                    "La transposición instrumental debe estar declarada al principio de la parte"
                                }
                                val chromatic = trans.childText("chromatic")?.trim()?.toIntOrNull()
                                    ?: error("Transposición cromática no válida")
                                val octaves = trans.childText("octave-change")?.trim()?.toIntOrNull() ?: 0
                                val semitones = chromatic + 12 * octaves
                                require(semitones in -48..48) { "Transposición fuera de rango" }
                                require(previousTranspose == null || previousTranspose == semitones) {
                                    "Cambios de transposición durante la obra no admitidos"
                                }
                                previousTranspose = semitones
                                transposition = InstrumentTransposition(semitones)
                            }
                        }
                        "direction" -> {
                            item.child("sound")?.let(::requireNoJumps)
                            val soundTempo = item.child("sound")?.getAttribute("tempo")?.takeIf { it.isNotBlank() }
                            val metronome = item.child("direction-type")?.child("metronome")
                            val rawBpm = soundTempo ?: metronome?.let { m ->
                                require(m.childText("beat-unit")?.trim() == "quarter" && m.children("beat-unit-dot").isEmpty()) {
                                    "Metronomo con otra unidad no admitido sin tempo de referencia"
                                }
                                m.childText("per-minute")
                            }
                            if (rawBpm != null) {
                                require(cursor == Fraction.ZERO) { "Cambios de tempo dentro de un compás aún no admitidos" }
                                val bpm = parseBpm(rawBpm, warnings)
                                setConsistent(tempoDefs, measureNumber, bpm, "tempo")
                                seenSound = true
                            }
                            item.child("direction-type")?.child("dynamics")?.let { dynamics ->
                                val tags = dynamics.directChildren().map { it.tagName }
                                val mark = DynamicMark.entries.firstOrNull { it.symbol in tags }
                                if (mark == null || tags.size != 1) {
                                    warnings.add("Dinámica MusicXML no admitida; se ha omitido")
                                } else {
                                    val staff = item.childText("staff")?.trim()?.toIntOrNull() ?: 1
                                    val voice = item.childText("voice")?.trim().orEmpty().ifBlank { "1" }
                                    pendingDynamics[Triple(staff, voice, cursor)] = mark
                                }
                            }
                            if (item.child("direction-type")?.child("words") != null) {
                                warnings.add("Textos de expresión MusicXML no se conservan")
                            }
                        }
                        "backup", "forward" -> {
                            require(divisions > 0) { "Faltan divisions antes de avanzar o retroceder" }
                            val delta = readDuration(item, divisions)
                            cursor = if (item.tagName == "backup") cursor - delta else cursor + delta
                            require(cursor >= Fraction.ZERO) { "Backup fuera del compás $measureNumber" }
                        }
                        "note" -> {
                            require(divisions > 0) { "Faltan divisions antes de las notas del compás $measureNumber" }
                            require(item.child("grace") == null) { "Notas de adorno sin duración aún no admitidas" }
                            require(item.child("unpitched") == null) { "Percusión sin altura aún no admitida" }
                            require(item.child("cue") == null) { "Notas cue aún no admitidas" }
                            val chord = item.child("chord") != null
                            val isRest = item.child("rest") != null
                            require(!chord || !isRest) { "Un silencio no puede formar un acorde" }
                            val duration = readDuration(item, divisions)
                            val timeModification = item.child("time-modification")
                            val triplet = NotationDurations.ofLength(duration)?.takeIf { it.triplet }
                            if (timeModification == null) {
                                require(triplet == null) { "Falta la indicación 3:2 para la duración $duration" }
                            } else {
                                val actual = timeModification.childText("actual-notes")?.trim()?.toIntOrNull()
                                val normal = timeModification.childText("normal-notes")?.trim()?.toIntOrNull()
                                require(actual == 3 && normal == 2 && triplet != null &&
                                    item.children("dot").isEmpty() &&
                                    item.childText("type")?.trim() == when (triplet.base) {
                                        Fraction.ONE -> "quarter"
                                        Fraction.of(1, 2) -> "eighth"
                                        Fraction.of(1, 4) -> "16th"
                                        Fraction.of(1, 8) -> "32nd"
                                        else -> null
                                    } &&
                                    timeModification.childText("normal-type")?.trim()?.let { type ->
                                        type == item.childText("type")?.trim()
                                    } != false) {
                                    "Solo se importan tresillos simples 3:2 (sin puntillo) con duración y figura coherentes"
                                }
                            }
                            val staffNumber = item.childText("staff")?.trim()?.toIntOrNull() ?: 1
                            require(staffNumber in 1..staffCount) { "Nota dirigida a un pentagrama inexistente" }
                            val staffIndex = staffNumber - 1
                            val voiceLabel = item.childText("voice")?.trim().orEmpty().ifBlank { "1" }
                            val voiceMap = voiceIds[staffIndex]
                            val voiceNumber = voiceMap.getOrPut(voiceLabel) {
                                require(voiceMap.size < 2) { "Más de dos voces en un pentagrama; importación cancelada" }
                                voiceMap.size + 1
                            }
                            val events = eventMaps[staffIndex].getOrPut(voiceNumber) { mutableListOf() }
                            val tieStart = item.children("tie").any { it.getAttribute("type") == "start" } ||
                                item.child("notations")?.children("tied")?.any { it.getAttribute("type") == "start" } == true
                            val tieStop = item.children("tie").any { it.getAttribute("type") == "stop" } ||
                                item.child("notations")?.children("tied")?.any { it.getAttribute("type") == "stop" } == true
                            val at = if (chord) latest[VoiceKey(staffNumber, voiceLabel)]?.second?.at
                                ?: error("Acorde sin primera nota") else cursor
                            val articulationElement = item.child("notations")?.child("articulations")
                            val recognized = mutableSetOf<NoteArticulation>()
                            articulationElement?.directChildren()?.forEach { mark ->
                                val itemArticulation = when (mark.tagName) {
                                    "staccato" -> NoteArticulation.STACCATO
                                    "tenuto" -> NoteArticulation.TENUTO
                                    "accent" -> NoteArticulation.ACCENT
                                    else -> null
                                }
                                if (itemArticulation != null) recognized += itemArticulation
                                else warnings.add("Articulaciones MusicXML adicionales no se conservan")
                            }
                            val event = if (isRest) ScoreEvent.Rest(idFactory(), at, duration)
                                else ScoreEvent.Note(idFactory(), at, duration,
                                    listOf(parsePitch(item, transposition)), tieStop, tieStart,
                                    recognized, if (!chord) pendingDynamics.remove(
                                        Triple(staffNumber, voiceLabel, at)) else null)
                            if (item.child("notations")?.let { n -> n.child("slur") != null ||
                                    n.child("ornaments") != null || n.child("technical") != null } == true ||
                                item.child("lyric") != null) {
                                warnings.add("Letras, ornamentos, técnicos y ligaduras de expresión no se conservan; las ligaduras de unión sí")
                            }
                            if (chord) {
                                val last = latest[VoiceKey(staffNumber, voiceLabel)] ?: error("Acorde incompleto")
                                val prior = last.second
                                require(event is ScoreEvent.Note && prior.duration == duration &&
                                    prior.tiedFromPrevious == tieStop && prior.tiedToNext == tieStart) {
                                    "Acorde con duraciones o ligaduras independientes aún no admitido"
                                }
                                val newNote = prior.copy(pitches = prior.pitches + event.pitches)
                                events[last.first] = newNote
                                latest[VoiceKey(staffNumber, voiceLabel)] = last.first to newNote
                            } else {
                                events += event
                                if (event is ScoreEvent.Note) latest[VoiceKey(staffNumber, voiceLabel)] = events.lastIndex to event
                                else latest.remove(VoiceKey(staffNumber, voiceLabel))
                                cursor += duration
                            }
                            eventCount++
                            require(eventCount <= MAX_NOTES) { "Hay demasiadas notas en la parte" }
                        }
                        "barline" -> {
                            val location = item.getAttribute("location").ifBlank { "right" }
                            require(location == "left" || location == "right") {
                                "Posición de barra de repetición no admitida"
                            }
                            var mark = marks[measureNumber] ?: XmlRepeatMarks()
                            item.child("repeat")?.let { repeat ->
                                require(repeat.getAttribute("times").let { it.isBlank() || it == "2" }) {
                                    "Solo se admiten repeticiones de dos pasadas"
                                }
                                when (repeat.getAttribute("direction")) {
                                    "forward" -> {
                                        require(location == "left" && !mark.begin) { "Repetición de inicio duplicada o mal situada" }
                                        mark = mark.copy(begin = true)
                                    }
                                    "backward" -> {
                                        require(location == "right" && !mark.end) { "Repetición de fin duplicada o mal situada" }
                                        mark = mark.copy(end = true)
                                    }
                                    else -> error("Dirección de repetición no admitida")
                                }
                            }
                            item.child("ending")?.let { ending ->
                                val number = ending.getAttribute("number").trim()
                                val type = ending.getAttribute("type")
                                require(number == "1" || number == "2") {
                                    "Solo se admiten casillas de 1.ª y 2.ª vez"
                                }
                                require(type in listOf("start", "stop", "discontinue")) {
                                    "Tipo de casilla de repetición no admitido"
                                }
                                require((type == "start") == (location == "left")) {
                                    "Las casillas deben comenzar al inicio y terminar al final de un compás"
                                }
                                mark = when (number to type) {
                                    "1" to "start" -> mark.copy(firstBegin = true)
                                    "2" to "start" -> mark.copy(secondBegin = true)
                                    "1" to "stop", "1" to "discontinue" -> mark.copy(firstEnd = true)
                                    else -> mark.copy(secondEnd = true)
                                }
                            }
                            marks[measureNumber] = mark
                        }
                        "harmony", "figured-bass" -> warnings.add("Los cifrados y textos armónicos no se conservan")
                        "print", "direction-type" -> Unit // layout-only markup
                        else -> if (item.tagName !in listOf("sound")) {
                            warnings.add("Algunos elementos de presentación del MusicXML se omiten")
                        }
                    }
                }
                if (!seenSound && measureElement.getElementsByTagName("sound").length > 0) {
                    // A standalone <sound tempo="..."/> is valid, in addition to <direction>.
                    measureElement.children("sound").forEach { sound ->
                        requireNoJumps(sound)
                        val tempo = sound.getAttribute("tempo").takeIf { it.isNotBlank() }
                        if (tempo != null) setConsistent(tempoDefs, measureNumber, parseBpm(tempo, warnings), "tempo")
                    }
                }
                if (implicitPickup) {
                    // A MusicXML pickup normally has less material than the declared meter.
                    // <backup> may rewind the cursor, so keep the maximum of ALL voices
                    // plus explicit <forward> material (our own exporter pads to length).
                    val longestEvent = eventMaps.flatMap { it.values.flatMap { events -> events } }
                        .maxOfOrNull { it.at + it.duration } ?: Fraction.ZERO
                    pickupCandidates += maxOf(cursor, longestEvent)
                }
                for (staffIndex in 0 until staffCount) {
                    val voices = eventMaps[staffIndex].toSortedMap().map { (number, events) ->
                        Voice(idFactory(), number, events.sortedBy { it.at })
                    }.ifEmpty { listOf(Voice(idFactory(), 1, emptyList())) }
                    staffMeasures[staffIndex] += Measure(idFactory(), measureNumber, voices)
                }
            }
            repeatByPart += marks.toMap()
            val instrument = if (def.instrument != null || transposition.soundingMinusWritten != 0) {
                val assigned = def.instrument ?: InstrumentAssignment(def.name)
                assigned.copy(transposition = transposition)
            } else null
            ScorePart(idFactory(), def.name, instrument, staffMeasures.mapIndexed { i, ms ->
                Staff(idFactory(), initialClefs[i], ms, clefChanges[i])
            })
        }
        if (parts.map { it.staves.first().measures.size }.distinct().size > 1) {
            warnings.add("Las partes tienen distinto número de compases; no se han inventado notas")
        }
        // Repeat symbols belong to every part; conflicting barlines are not guessed.
        require(repeatByPart.distinct().size == 1) {
            "Las repeticiones son distintas entre las partes del MusicXML"
        }
        val parsedRepeats = parseRepeats(repeatByPart.first())
        require(pickupFlags.distinct().size == 1) {
            "Las partes discrepan sobre si el primer compás es una anacrusa"
        }
        val initialMeter = meterDefs[1] ?: Meter(4, 4)
        val pickup = if (pickupFlags.first()) {
            pickupCandidates.maxOrNull()?.also {
                require(it > Fraction.ZERO && it < initialMeter.quarterNoteLength) {
                    "La longitud de la anacrusa MusicXML es inválida"
                }
            } ?: error("Anacrusa MusicXML vacía o incompleta")
        } else null
        val initialKey = keyDefs[1] ?: KeySignature(0, Mode.MAJOR)
        val initialTempo = tempoDefs[1] ?: 120
        val score = ScoreDocument(
            id = idFactory(), title = title.trim().take(200).ifBlank { "Partitura importada" },
            composer = composer, createdAtEpochMs = nowMs, modifiedAtEpochMs = nowMs,
            initialMeter = initialMeter, initialKey = initialKey, initialTempoBpm = initialTempo,
            parts = parts,
            meterChanges = meterDefs.filterKeys { it > 1 }.map { (n, meter) -> MeterChange(MusicalMoment(n), meter) },
            keyChanges = keyDefs.filterKeys { it > 1 }.map { (n, key) -> KeyChange(MusicalMoment(n), key) },
            tempoChanges = tempoDefs.filterKeys { it > 1 }.map { (n, bpm) -> TempoChange(MusicalMoment(n), bpm) },
            repeats = parsedRepeats,
            pickupLength = pickup
        )
        try {
            ScoreValidator.requireValid(score)
            validateTies(score)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("El MusicXML contiene ritmos, ligaduras o alturas no representables: ${e.message}", e)
        }
        return MusicXmlImportResult(score, warnings.toList())
    }

    /** Conservative MusicXML volta import: adjacent 1st/2nd endings, 2 passes. */
    private fun parseRepeats(marks: Map<Int, XmlRepeatMarks>): List<RepeatSection> {
        val sections = mutableListOf<RepeatSection>()
        var repeatStart: Int? = null
        var firstStart: Int? = null
        var pending: PendingVolta? = null
        var secondOpen = false
        for ((measure, mark) in marks.toSortedMap()) {
            if (mark.begin) {
                require(repeatStart == null && pending == null) { "Repeticiones anidadas no admitidas" }
                repeatStart = measure
            }
            if (mark.firstBegin) {
                require(repeatStart != null && firstStart == null) { "Primera casilla sin repetición" }
                firstStart = measure
            }
            if (mark.secondBegin) {
                require(pending != null && measure == pending.end + 1 && !secondOpen) {
                    "La segunda casilla debe empezar justo tras el signo :|"
                }
                secondOpen = true
            }
            if (mark.firstEnd) require(firstStart != null && mark.end) {
                "La primera casilla debe terminar en el signo :|"
            }
            if (mark.end) {
                val start = repeatStart ?: error("Fin de repetición sin inicio |:")
                require(measure >= start) { "Repetición invertida" }
                if (firstStart != null) {
                    require(mark.firstEnd) { "Falta el final de la primera casilla" }
                    pending = PendingVolta(start, measure, firstStart!!)
                } else {
                    require(!mark.firstEnd) { "Primera casilla incompleta" }
                    sections += RepeatSection(start, measure)
                }
                repeatStart = null
                firstStart = null
            }
            if (mark.secondEnd) {
                val volta = pending ?: error("Segunda casilla sin primera")
                require(secondOpen && measure >= volta.end + 1) { "Segunda casilla incompleta" }
                sections += RepeatSection(volta.start, volta.end, volta.firstStart, measure)
                pending = null
                secondOpen = false
            }
            require(!mark.firstEnd || mark.end) { "Casilla de primera vez sin cierre" }
        }
        require(repeatStart == null && pending == null && !secondOpen && firstStart == null) {
            "Hay repeticiones o casillas sin cerrar"
        }
        return sections
    }

    private fun requireNoJumps(sound: Element) {
        require(listOf("dacapo", "dalsegno", "tocoda", "coda", "fine", "segno").none {
            sound.getAttribute(it).isNotBlank()
        }) { "Saltos de reproducción y repeticiones aún no admitidos" }
    }

    private fun validateTies(score: ScoreDocument) {
        score.parts.forEach { part -> part.staves.forEach { staff ->
            val voiceNumbers = staff.measures.flatMap { it.voices }.map { it.number }.distinct()
            voiceNumbers.forEach { number ->
                val timeline = staff.measures.flatMap { measure ->
                    measure.voices.firstOrNull { it.number == number }?.events.orEmpty()
                        .map { measure.number to it }
                }
                timeline.forEachIndexed { index, (measureNumber, event) ->
                    if (event !is ScoreEvent.Note) return@forEachIndexed
                    if (event.tiedToNext) {
                        val next = timeline.getOrNull(index + 1) ?: error("Ligadura sin nota de continuación")
                        val following = next.second
                        require(following is ScoreEvent.Note && following.tiedFromPrevious &&
                            following.pitches == event.pitches) { "Ligadura con altura distinta o interrumpida" }
                        if (next.first == measureNumber) {
                            require(following.at == event.at + event.duration) { "Ligadura con silencio intermedio" }
                        } else {
                            require(next.first == measureNumber + 1 && following.at == Fraction.ZERO &&
                                event.at + event.duration == ScoreEditing.measureLength(score, measureNumber)) {
                                "Ligadura a otro compás sin continuidad"
                            }
                        }
                    }
                    if (event.tiedFromPrevious) {
                        val prior = timeline.getOrNull(index - 1)?.second
                        require(prior is ScoreEvent.Note && prior.tiedToNext && prior.pitches == event.pitches) {
                            "Ligadura de llegada sin nota de origen"
                        }
                    }
                }
            }
        } }
    }

    private fun inferStaffCount(measures: List<Element>): Int {
        var maximum = 1
        measures.forEach { measure -> measure.directChildren().forEach { child ->
            if (child.tagName == "attributes") {
                child.childText("staves")?.trim()?.toIntOrNull()?.let { maximum = maxOf(maximum, it) }
                child.children("clef").forEach { c ->
                    maximum = maxOf(maximum, c.getAttribute("number").ifBlank { "1" }.toIntOrNull() ?: 1)
                }
            }
            if (child.tagName == "note") {
                child.childText("staff")?.trim()?.toIntOrNull()?.let { maximum = maxOf(maximum, it) }
            }
        } }
        return maximum
    }

    private fun parsePitch(note: Element, transposition: InstrumentTransposition): NotatedPitch {
        val pitch = note.child("pitch") ?: error("Nota sin altura ni silencio")
        val step = try { NoteStep.valueOf(pitch.childText("step")?.trim().orEmpty()) }
            catch (_: IllegalArgumentException) { error("Nombre de nota no admitido") }
        val alterText = pitch.childText("alter")?.trim()
        val alter = if (alterText.isNullOrEmpty()) 0 else alterText.toIntOrNull()
            ?: error("Alteración microtonal aún no admitida")
        val octave = pitch.childText("octave")?.trim()?.toIntOrNull() ?: error("Octava no válida")
        return NotatedPitch.fromWritten(WrittenPitch(SpelledPitchClass(step, alter), octave), transposition)
    }

    private fun readDuration(element: Element, divisions: Int): Fraction {
        val ticks = element.childText("duration")?.trim()?.toLongOrNull() ?: error("Duración MusicXML no válida")
        require(ticks > 0 && ticks <= 2_000_000_000L) { "Duración MusicXML fuera de rango" }
        return Fraction.of(ticks, divisions.toLong())
    }

    private fun parseBpm(raw: String, warnings: MutableSet<String>): Int {
        val exact = runCatching { BigDecimal(raw.trim()) }.getOrNull()
            ?: error("Tempo musical no válido")
        val rounded = exact.setScale(0, java.math.RoundingMode.HALF_UP).intValueExact()
        require(rounded in 20..400) { "Tempo fuera del rango admitido (20-400 BPM)" }
        if (exact.compareTo(BigDecimal(rounded)) != 0) warnings.add("Los tempos decimales se redondean al BPM más próximo")
        return rounded
    }

    private fun <T> setConsistent(target: MutableMap<Int, T>, measure: Int, value: T, label: String) {
        require(target[measure] == null || target[measure] == value) {
            "Conflicto de $label entre partes en el compás $measure"
        }
        target[measure] = value
    }

    private fun secureParse(raw: ByteArray): org.w3c.dom.Document {
        // Classical MusicXML often has a PUBLIC DTD. Remove the limited external
        // declaration only; never fetch it, never allow an internal subset.
        val ascii = raw.toString(Charsets.UTF_8)
        if (raw.size >= 4 && ((raw[0] == 0xff.toByte() && raw[1] == 0xfe.toByte()) ||
                (raw[0] == 0xfe.toByte() && raw[1] == 0xff.toByte()))) {
            val decoded = raw.toString(if (raw[0] == 0xff.toByte()) Charsets.UTF_16LE else Charsets.UTF_16BE)
            require(!decoded.contains("<!DOCTYPE", ignoreCase = true) &&
                !decoded.contains("<!ENTITY", ignoreCase = true)) {
                "Los XML UTF-16 con DTD/entidades no están admitidos"
            }
        }
        val doctype = Regex("<!DOCTYPE", RegexOption.IGNORE_CASE)
        val safeBytes = if (doctype.containsMatchIn(ascii)) {
            val external = Regex("<!DOCTYPE\\s+score-partwise\\s+(?:PUBLIC\\s+['\"][^'\"]*['\"]\\s+['\"][^'\"]*['\"]|SYSTEM\\s+['\"][^'\"]*['\"])\\s*>",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            val declaration = external.find(ascii) ?: error("DOCTYPE con entidades internas no admitido")
            val without = ascii.removeRange(declaration.range)
            require(!doctype.containsMatchIn(without) && !Regex("<!ENTITY", RegexOption.IGNORE_CASE).containsMatchIn(without)) {
                "Entidades XML no admitidas"
            }
            // Parser receives only local XML, with built-in entities (&amp; etc).
            without.toByteArray(Charsets.UTF_8)
        } else raw
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        factory.isExpandEntityReferences = false
        runCatching { factory.isXIncludeAware = false }
        listOf(
            XMLConstants.FEATURE_SECURE_PROCESSING to true,
            "http://apache.org/xml/features/disallow-doctype-decl" to true,
            "http://xml.org/sax/features/external-general-entities" to false,
            "http://xml.org/sax/features/external-parameter-entities" to false,
            "http://apache.org/xml/features/nonvalidating/load-external-dtd" to false
        ).forEach { (feature, value) -> runCatching { factory.setFeature(feature, value) } }
        runCatching { factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "") }
        runCatching { factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "") }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        return try { builder.parse(ByteArrayInputStream(safeBytes)) }
        catch (e: Exception) { throw IllegalArgumentException("XML no válido o con entidades no admitidas: ${e.message}", e) }
    }

    private fun extractMxl(data: ByteArray): ByteArray {
        val entries = linkedMapOf<String, ByteArray>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(data)).use { zip ->
            var count = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                count++
                require(count <= MAX_ZIP_ENTRIES) { "El MXL contiene demasiados archivos" }
                if (!entry.isDirectory) {
                    val path = entry.name.replace('\\', '/')
                    require(path.isNotBlank() && !path.startsWith('/') &&
                        path.split('/').none { it == ".." || it == "." }) { "Ruta ZIP insegura" }
                    require(path !in entries) { "Entradas duplicadas en MXL" }
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = zip.read(buf)
                        if (n < 0) break
                        total += n
                        require(total <= 12 * 1024 * 1024 && out.size() + n <= MAX_XML_BYTES) {
                            "MXL descomprimido demasiado grande"
                        }
                        out.write(buf, 0, n)
                    }
                    entries[path] = out.toByteArray()
                }
                zip.closeEntry()
            }
        }
        val container = entries["META-INF/container.xml"]
            ?: error("El MXL no contiene META-INF/container.xml")
        val rootfiles = secureParse(container).documentElement
            .getElementsByTagName("rootfile")
        require(rootfiles.length in 1..8) { "El MXL no declara una partitura principal" }
        val main = (rootfiles.item(0) as Element).getAttribute("full-path")
        require(main.isNotBlank() && !main.startsWith('/') && main.split('/').none { it == ".." }) {
            "Ruta MusicXML principal insegura"
        }
        return entries[main] ?: error("No se encuentra la partitura declarada dentro del MXL")
    }
}

private fun Element.directChildren(): List<Element> = (0 until childNodes.length)
    .mapNotNull { childNodes.item(it) as? Element }
private fun Element.children(tag: String): List<Element> = directChildren().filter { it.tagName == tag }
private fun Element.child(tag: String): Element? = directChildren().firstOrNull { it.tagName == tag }
private fun Element.childText(tag: String): String? = child(tag)?.textContent
