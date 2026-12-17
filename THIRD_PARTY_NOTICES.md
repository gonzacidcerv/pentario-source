# Licencias y atribuciones

El código propio de PENTARIO se distribuye bajo **GPL-3.0-or-later**; consultar [LICENSE](LICENSE). Las dependencias mantienen sus licencias originales.

- **FluidR3Mono_GM SoundFont:** licencia MIT. Los autores y términos íntegros están en [soundbank-source/LICENSE.FluidR3Mono-MIT.txt](soundbank-source/LICENSE.FluidR3Mono-MIT.txt) y en el aviso incluido con el proyecto Android. El banco PCM de la APK se genera desde ese SoundFont; el archivo SoundFont original y FluidSynth no se incluyen en el APK.
- **Noto Music:** el contorno del símbolo de clave de sol en `app/src/main/java/org/partituras/app/notation/ScoreGlyphs.kt` está adaptado del glifo Unicode U+1D11E de Noto Music, Google LLC, bajo SIL Open Font License 1.1; no se distribuye el archivo tipográfico. Copyright 2010, 2012-2020 Google Inc.; 2015-2020 Google LLC. https://openfontlicense.org/open-font-license-official-text/
- **Kotlin, Android Gradle Plugin, Gradle y AndroidX**: herramientas y bibliotecas de acuerdo con sus respectivas licencias, principalmente Apache License 2.0.
- **JUnit 4:** utilizado en las pruebas; Eclipse Public License 1.0, no se incluye en el APK de producción.

Consultar los archivos de compilación `build.gradle.kts`, `app/build.gradle.kts` y `core-score/build.gradle.kts` para las versiones exactas de dependencias.
