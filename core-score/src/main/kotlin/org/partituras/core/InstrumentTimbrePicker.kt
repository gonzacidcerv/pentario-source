package org.partituras.core

/** Keep the document's imported MIDI patch usable when editing a part. */
data class TimbrePickerOption(val label: String, val storedName: String?, val program: Int?)

object InstrumentTimbrePicker {
    /**
     * Pressing Guardar without changing a selection must not discard an
     * imported program outside PENTARIO's 13 presets or its original name.
     */
    fun options(current: InstrumentAssignment?): List<TimbrePickerOption> {
        val standard = InstrumentTimbres.selectablePresets.map {
            TimbrePickerOption(it.displayName, it.displayName, it.gmProgram)
        }
        val program = current?.gmProgramZeroBased
        val custom = if (program != null && standard.none { it.program == program }) {
            TimbrePickerOption("${current.name} (actual · GM ${program + 1})", current.name, program)
        } else null
        return listOf(TimbrePickerOption("Piano por defecto (igual que Piano)", null, null)) +
            listOfNotNull(custom) + standard
    }
}
