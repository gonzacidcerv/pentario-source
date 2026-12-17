# PENTARIO 1.1.7

Editor de partituras para Android. **Código abierto GPL-3.0-or-later**.

- Versión de producción: **1.1.7**, `versionCode 95`, paquete `org.partituras.app`.
- Código Android: `app/`; motor musical y pruebas: `core-score/`.
- Los archivos musicales se almacenan localmente; no hay cuentas, publicidad ni analítica.
- La edición y la reproducción funcionan sin conexión. La distribución web puede consultar por HTTPS `https://pentario.pages.dev/version.json` para informar de nuevas versiones; no transmite partituras.
- Permisos y tratamiento de datos: [PRIVACIDAD.md](PRIVACIDAD.md).
- Código y dependencias: [LICENSE](LICENSE), [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Compilación

Requisitos: JDK 17, Android SDK (API 36, Build Tools 35.0.0), Bash, Python 3 y herramientas de audio de Ubuntu para generar el banco FluidR3Mono (MIT). Gradle y las dependencias Android se descargan al compilar. El wrapper oficial se obtiene y comprueba por SHA-256.

En Ubuntu, con Android SDK configurado:

```bash
bash scripts/prepare-wrapper.sh
bash scripts/prepare-mit-samples.sh
bash scripts/verify-project.sh
bash gradlew :core-score:test :app:testDebugUnitTest :app:assembleDebug
```

En `Actions` hay un flujo de compilación **manual** para generar y probar una APK debug. La variante debug usa el identificador `org.partituras.app.redesign`; no reemplaza la versión publicada. La APK de producción requiere el certificado privado del desarrollador, **no incluido** aquí.

El banco de audio no se distribuye con las fuentes: se genera a partir de FluidR3Mono (MIT) siguiendo [soundbank-source/README.md](soundbank-source/README.md) y el script `scripts/prepare-mit-samples.sh`. La APK distribuida sí incorpora el banco PCM generado.

**Nota de verificación:** disponer de estas fuentes no prueba por sí solo que una APK concreta se haya compilado a partir de ellas. Para identificar la APK también deben verificarse la firma digital y su huella SHA-256.
