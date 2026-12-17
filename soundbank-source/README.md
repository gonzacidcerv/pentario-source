# Banco de audio: fuente y regeneración

La APK de PENTARIO contiene 104 muestras PCM generadas a partir de **FluidR3Mono_GM.sf3** (MIT). El archivo SF3 original y el PCM generado no se incluyen en este repositorio.

En Ubuntu, con Python 3 y permisos para instalar los paquetes de construcción:

```sh
bash scripts/prepare-mit-samples.sh
python3 scripts/check-sampled-bank.py
```

El script instala el SoundFont MIT y las herramientas necesarias desde los repositorios de Ubuntu, verifica la licencia y genera `app/src/main/assets/soundbank/pentario-samples-v1.psb` y `GENERATED_FROM.txt`, incluyendo trazas de procedencia y hashes SHA-256. La aplicación reproduce esas muestras sin necesidad de conexión. Consultar [LICENSE.FluidR3Mono-MIT.txt](LICENSE.FluidR3Mono-MIT.txt).
