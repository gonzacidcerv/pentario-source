package org.partituras.app.ui

/** Text shared by the two help screens. Never reads scores or accesses the network. */
internal data class InformationSection(val heading: String, val body: String)

internal object AppInformationContent {
    const val author = "Gonzalo Cid Cervig\u00f3n"
    const val originalCredits = "Otra idea de Gonza para un mundo libre y sin anuncios"

    val about: List<InformationSection> = listOf(
        InformationSection(
            "Autor y prop\u00f3sito",
            "Creada por Gonzalo Cid Cervig\u00f3n. PENTARIO permite escribir, editar, escuchar e imprimir partituras directamente en Android. Sin publicidad y sin necesidad de crear una cuenta."
        ),
        InformationSection(
            "Privacidad y actualizaciones",
            "PENTARIO no recopila partituras ni contenido musical, no tiene publicidad ni analítica. Si están activadas las actualizaciones, consulta mediante HTTPS un archivo público de Cloudflare; el proveedor puede ver la dirección IP y datos técnicos de la conexión."
        ),
        InformationSection(
            "Datos guardados en el dispositivo",
            "Las partituras, las copias de recuperación y las preferencias de sonido e idioma se guardan en este dispositivo. No hay cuentas ni sincronización automática. La aplicación no realiza copias automáticas en la nube."
        ),
        InformationSection(
            "Archivos que decides compartir",
            "Solo se importan o exportan archivos cuando t\u00fa los eliges mediante el selector de Android. Si guardas un PDF o una copia ZIP en un proveedor externo, el tratamiento de ese archivo depende del proveedor que hayas elegido."
        ),
        InformationSection(
            "Conservaci\u00f3n y copias de seguridad",
            "Al desinstalar PENTARIO puedes perder las partituras locales. Antes de cambiar de m\u00f3vil, desinstalar o pasar a una versi\u00f3n con firma distinta, utiliza 'Guardar toda la biblioteca (.zip)' y conserva ese archivo en un lugar seguro."
        ),
        InformationSection(
            "Software libre y atribuciones",
            "El c\u00f3digo del proyecto se distribuye bajo GPL-3.0-or-later. Las muestras musicales proceden del banco FluidR3Mono (licencia MIT) y el dibujo de la clave de sol deriva de Noto Music (SIL Open Font License 1.1). Las licencias y atribuciones completas se incluyen con el c\u00f3digo fuente y el banco de sonido."
        )
    )

    val instructions: List<InformationSection> = listOf(
        InformationSection(
            "1. Crear y abrir una partitura",
            "En 'Tus composiciones', toca '+ Nueva partitura' y elige nombre, comp\u00e1s, armadura, tempo y clave. Para continuar una obra, toca su tarjeta. El editor guarda los cambios en el dispositivo."
        ),
        InformationSection(
            "2. Introducir notas y silencios",
            "Elige la figura rítmica, puntillos o tresillos. Escribe desde el piano de 88 teclas, que se desplaza horizontalmente, o toca un hueco del pentagrama en el modo de escritura. Si quieres modificar un compás existente, toca su encabezado o hueco; para volver a crear notas y compases nuevos, pulsa Escribir al final. Puedes ocultar el piano para leer mejor."
        ),
        InformationSection(
            "3. Seleccionar, cambiar y borrar",
            "Un toque corto sobre una nota la selecciona y muestra las herramientas habituales de edición. Con una nota seleccionada, toca una tecla del piano: cambia solo su altura, sin alterar duración, voz ni posición; el piano permite probar varias alturas seguidas. Mantén pulsada la cabeza de la nota para abrir las dinámicas (ppp a fff). Arrastra una nota verticalmente: cada semitono suena con el instrumento de su parte y se previsualiza en el pentagrama; al soltar se guarda una sola modificación que puedes deshacer. Si necesitas crear notas o compases nuevos, pulsa Escribir al final."
        ),
        InformationSection(
            "4. Ligadura de prolongaci\u00f3n",
            "Selecciona la primera nota (o acorde), elige la duraci\u00f3n de la siguiente y toca '\u2323 + igual'. Se a\u00f1ade la misma altura y queda ligada, incluso al pasar al comp\u00e1s siguiente. Tambi\u00e9n puedes introducir ambas notas y pulsar 'Ligar con siguiente'. No se repite el ataque."
        ),
        InformationSection(
            "5. Partes, voces y compases",
            "Abre Partes / voces para seleccionar instrumento y voz. Toca COMPÁS y escribe en su silencio o hueco. Al pulsar Escribir al final se desactiva el compás seleccionado y el piano vuelve a crear notas y compases nuevos. Acciones agrupa armadura, transposición, tempo, repeticiones independientes y exportación. Puedes cambiar la grafía enarmónica sin cambiar el sonido."
        ),
        InformationSection(
            "6. Reproducir y seguir la partitura",
            "Usa Reproducir, Pausa y Detener en la barra superior. Si seleccionas un compás o una nota, la reproducción puede empezar allí. Las notas que suenan se resaltan en rojo; puedes activar metrónomo y bucle de ensayo. Seleccionar una nota no modifica la reproducción ni la partitura."
        ),
        InformationSection(
            "7. Elegir y escuchar instrumentos",
            "Desde 'Partes / voces', abre el timbre de la parte. Escoge un instrumento y pulsa 'Escuchar timbre seleccionado' antes de guardar. Puedes comparar el modo 'Muestras' (grabaciones integradas) con 'Sintetizado' (motor ligero). Funciona sin Internet."
        ),
        InformationSection(
            "8. Importar y exportar archivos",
            "Desde la biblioteca importa MIDI (.mid), MusicXML (.musicxml o .mxl) o una copia PENTARIO (.json). Las acciones de cada partitura permiten exportar MIDI, MusicXML, MXL, JSON o PDF. MIDI no conserva siempre la graf\u00eda original al volver a importar."
        ),
        InformationSection(
            "9. Copia de seguridad de toda la biblioteca",
            "En la pantalla inicial toca 'Guardar toda la biblioteca (.zip)'. Para recuperarla, usa 'Recuperar biblioteca desde ZIP'. La recuperaci\u00f3n evita sobrescribir las partituras existentes y omite las copias id\u00e9nticas. Guarda el ZIP fuera del tel\u00e9fono antes de desinstalar."
        ),
        InformationSection(
            "10. PDF e impresi\u00f3n",
            "Elige 'Exportar PDF', revisa las opciones de maquetaci\u00f3n y guarda el archivo o abre la vista previa de impresi\u00f3n de Android. Revisa las p\u00e1ginas antes de imprimir una obra larga."
        )
    )
}
