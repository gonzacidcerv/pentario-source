package org.partituras.app.ui

fun main() {
    check(AppInformationContent.author == "Gonzalo Cid Cervig\u00f3n")
    check(AppInformationContent.originalCredits.contains("libre y sin anuncios"))
    check(AppInformationContent.about.size >= 6)
    check(AppInformationContent.instructions.size == 10)
    check(AppInformationContent.about.any { "no recopila partituras ni contenido musical" in it.body })
    check(AppInformationContent.about.any { "proveedor externo" in it.body })
    check(AppInformationContent.about.any { "dirección IP" in it.body })
    check(AppInformationContent.about.any { "FluidR3Mono" in it.body && "MIT" in it.body })
    check(AppInformationContent.instructions.any { "⌣ + igual" in it.body })
    check(AppInformationContent.instructions.any { "Recuperar biblioteca" in it.body })
    check(AppInformationContent.instructions.any { "MusicXML" in it.body && "MIDI" in it.body })
    check((AppInformationContent.about + AppInformationContent.instructions).all { it.heading.isNotBlank() && it.body.isNotBlank() })
    println("PENTARIO information screens: 11 content and privacy checks OK")
}
