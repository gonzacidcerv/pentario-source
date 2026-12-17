package org.partituras.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.partituras.core.*

/** Versioned, explicit and lossless JSON for all model fields introduced in schema v1. */
internal object ScoreJson {
    fun encode(score: ScoreDocument): String {
        ScoreValidator.requireValid(score)
        return JSONObject().apply {
            put("schemaVersion", score.schemaVersion)
            put("id", score.id)
            put("title", score.title)
            put("composer", score.composer ?: JSONObject.NULL)
            put("createdAtEpochMs", score.createdAtEpochMs)
            put("modifiedAtEpochMs", score.modifiedAtEpochMs)
            put("initialMeter", meter(score.initialMeter))
            put("initialKey", key(score.initialKey))
            put("initialTempoBpm", score.initialTempoBpm)
            put("parts", arr(score.parts.map(::part)))
            put("keyChanges", arr(score.keyChanges.map { JSONObject().put("at", moment(it.at)).put("key", key(it.key)) }))
            put("meterChanges", arr(score.meterChanges.map { JSONObject().put("at", moment(it.at)).put("meter", meter(it.meter)) }))
            put("tempoChanges", arr(score.tempoChanges.map { JSONObject().put("at", moment(it.at)).put("bpm", it.bpm) }))
            put("pickupLength", score.pickupLength?.let(::fraction) ?: JSONObject.NULL)
            put("repeats", arr(score.repeats.map { repeat -> JSONObject().apply {
                put("startMeasure", repeat.startMeasure)
                put("endMeasure", repeat.endMeasure)
                put("firstEndingStartMeasure", repeat.firstEndingStartMeasure ?: JSONObject.NULL)
                put("secondEndingEndMeasure", repeat.secondEndingEndMeasure ?: JSONObject.NULL)
            } }))
        }.toString(2)
    }

    fun decode(raw: String): ScoreDocument {
        val json = JSONObject(raw)
        require(json.getInt("schemaVersion") == NATIVE_SCORE_SCHEMA_VERSION) {
            "El documento requiere una versión del formato que todavía no está soportada"
        }
        val result = ScoreDocument(
            schemaVersion = json.getInt("schemaVersion"),
            id = json.getString("id"),
            title = json.getString("title"),
            composer = if (json.isNull("composer")) null else json.getString("composer"),
            createdAtEpochMs = json.getLong("createdAtEpochMs"),
            modifiedAtEpochMs = json.getLong("modifiedAtEpochMs"),
            initialMeter = readMeter(json.getJSONObject("initialMeter")),
            initialKey = readKey(json.getJSONObject("initialKey")),
            initialTempoBpm = json.getInt("initialTempoBpm"),
            parts = json.getJSONArray("parts").objects().map(::readPart),
            keyChanges = json.getJSONArray("keyChanges").objects().map {
                KeyChange(readMoment(it.getJSONObject("at")), readKey(it.getJSONObject("key")))
            },
            meterChanges = json.getJSONArray("meterChanges").objects().map {
                MeterChange(readMoment(it.getJSONObject("at")), readMeter(it.getJSONObject("meter")))
            },
            tempoChanges = json.getJSONArray("tempoChanges").objects().map {
                TempoChange(readMoment(it.getJSONObject("at")), it.getInt("bpm"))
            },
            pickupLength = if (json.isNull("pickupLength")) null
                else readFraction(json.getJSONObject("pickupLength")),
            repeats = json.optJSONArray("repeats")?.objects()?.map { item ->
                RepeatSection(
                    startMeasure = item.getInt("startMeasure"),
                    endMeasure = item.getInt("endMeasure"),
                    firstEndingStartMeasure = if (item.isNull("firstEndingStartMeasure")) null
                        else item.getInt("firstEndingStartMeasure"),
                    secondEndingEndMeasure = if (item.isNull("secondEndingEndMeasure")) null
                        else item.getInt("secondEndingEndMeasure")
                )
            } ?: emptyList()
        )
        ScoreValidator.requireValid(result)
        return result
    }

    private fun part(p: ScorePart): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("instrument", p.instrument?.let { JSONObject().apply {
            put("name", it.name)
            put("gmProgramZeroBased", it.gmProgramZeroBased ?: JSONObject.NULL)
            put("soundingMinusWritten", it.transposition.soundingMinusWritten)
        } } ?: JSONObject.NULL)
        put("staves", arr(p.staves.map(::staff)))
    }

    private fun staff(s: Staff): JSONObject = JSONObject().apply {
        put("id", s.id)
        put("clef", s.clef.name)
        put("measures", arr(s.measures.map(::measure)))
        put("clefChanges", arr(s.clefChanges.map { JSONObject().apply {
            put("measureNumber", it.measureNumber)
            put("clef", it.clef.name)
        } }))
    }

    private fun measure(m: Measure): JSONObject = JSONObject().apply {
        put("id", m.id)
        put("number", m.number)
        put("voices", arr(m.voices.map(::voice)))
    }

    private fun voice(v: Voice): JSONObject = JSONObject().apply {
        put("id", v.id)
        put("number", v.number)
        put("events", arr(v.events.map(::event)))
    }

    private fun event(e: ScoreEvent): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("at", fraction(e.at))
        put("duration", fraction(e.duration))
        when (e) {
            is ScoreEvent.Note -> {
                put("kind", "NOTE")
                put("pitches", arr(e.pitches.map { p -> JSONObject().apply {
                    put("step", p.written.pitchClass.step.name)
                    put("alteration", p.written.pitchClass.alteration)
                    put("octave", p.written.octave)
                    put("concertMidi", p.concert.midi)
                } }))
                put("tiedFromPrevious", e.tiedFromPrevious)
                put("tiedToNext", e.tiedToNext)
                put("articulations", JSONArray().apply {
                    e.articulations.sortedBy { it.ordinal }.forEach { put(it.name) }
                })
                put("dynamic", e.dynamic?.name ?: JSONObject.NULL)
            }
            is ScoreEvent.Rest -> put("kind", "REST")
        }
    }

    private fun readPart(p: JSONObject): ScorePart {
        val ins = if (p.isNull("instrument")) null else p.getJSONObject("instrument").let {
            InstrumentAssignment(
                name = it.getString("name"),
                gmProgramZeroBased = if (it.isNull("gmProgramZeroBased")) null else it.getInt("gmProgramZeroBased"),
                transposition = InstrumentTransposition(it.getInt("soundingMinusWritten"))
            )
        }
        return ScorePart(
            id = p.getString("id"), name = p.getString("name"), instrument = ins,
            staves = p.getJSONArray("staves").objects().map { s ->
                Staff(
                    id = s.getString("id"),
                    clef = Clef.valueOf(s.getString("clef")),
                    clefChanges = s.optJSONArray("clefChanges")?.objects()?.map { item ->
                        StaffClefChange(item.getInt("measureNumber"), Clef.valueOf(item.getString("clef")))
                    } ?: emptyList(),
                    measures = s.getJSONArray("measures").objects().map { m ->
                        Measure(
                            id = m.getString("id"), number = m.getInt("number"),
                            voices = m.getJSONArray("voices").objects().map { v ->
                                Voice(
                                    id = v.getString("id"), number = v.getInt("number"),
                                    events = v.getJSONArray("events").objects().map(::readEvent)
                                )
                            }
                        )
                    }
                )
            }
        )
    }

    private fun readEvent(e: JSONObject): ScoreEvent {
        val id = e.getString("id")
        val at = readFraction(e.getJSONObject("at"))
        val duration = readFraction(e.getJSONObject("duration"))
        return when (e.getString("kind")) {
            "REST" -> ScoreEvent.Rest(id, at, duration)
            "NOTE" -> ScoreEvent.Note(
                id = id, at = at, duration = duration,
                pitches = e.getJSONArray("pitches").objects().map {
                    NotatedPitch(
                        written = WrittenPitch(
                            SpelledPitchClass(NoteStep.valueOf(it.getString("step")), it.getInt("alteration")),
                            it.getInt("octave")
                        ),
                        concert = ConcertPitch(it.getInt("concertMidi"))
                    )
                },
                tiedFromPrevious = e.getBoolean("tiedFromPrevious"),
                tiedToNext = e.getBoolean("tiedToNext"),
                articulations = e.optJSONArray("articulations")?.let { values ->
                    (0 until values.length()).map { index ->
                        NoteArticulation.valueOf(values.getString(index))
                    }.toSet()
                } ?: emptySet(),
                dynamic = e.optString("dynamic").takeIf { it.isNotBlank() && it != "null" }
                    ?.let(DynamicMark::valueOf)
            )
            else -> error("Unknown event kind")
        }
    }

    private fun meter(m: Meter) = JSONObject().put("numerator", m.numerator).put("denominator", m.denominator)
    private fun readMeter(m: JSONObject) = Meter(m.getInt("numerator"), m.getInt("denominator"))
    private fun key(k: KeySignature) = JSONObject().put("fifths", k.fifths).put("mode", k.mode.name)
    private fun readKey(k: JSONObject) = KeySignature(k.getInt("fifths"), Mode.valueOf(k.getString("mode")))
    private fun fraction(f: Fraction) = JSONObject().put("num", f.numerator).put("den", f.denominator)
    private fun readFraction(f: JSONObject) = Fraction.of(f.getLong("num"), f.getLong("den"))
    private fun moment(m: MusicalMoment) = JSONObject().put("measureNumber", m.measureNumber).put("offset", fraction(m.offset))
    private fun readMoment(m: JSONObject) = MusicalMoment(m.getInt("measureNumber"), readFraction(m.getJSONObject("offset")))
    private fun arr(items: List<JSONObject>): JSONArray = JSONArray().apply { items.forEach(::put) }
    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)
}
