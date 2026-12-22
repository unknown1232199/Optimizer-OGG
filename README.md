# Optimizer-OGG

Aplicación Android para optimizar archivos Ogg Vorbis **sin recodificar el audio**.

## Qué hace

- Busca recursivamente archivos `.ogg`, `.oga` y `.opus` en varias carpetas.
- Identifica el contenido por los paquetes Ogg/Vorbis, no por la extensión.
- Usa **OptiVorbis 0.3.2** para optimizar streams Vorbis compatibles.
- No convierte Opus ni otros códecs a Vorbis.
- No vuelve a codificar el audio ni modifica el bitrate.
- Conserva explícitamente el vendor string y todos los campos de comentarios Vorbis.
- Rechaza contenedores Ogg con varios streams lógicos, porque OptiVorbis no copia los streams no Vorbis.
- Verifica los CRC de las páginas Ogg durante la inspección.
- Si el archivo no es compatible, está dañado, falla la optimización o el candidato no supera la validación, copia el original.
- Si la salida no es más pequeña, conserva el original.
- Mantiene intactas las carpetas de origen y procesa los archivos secuencialmente.
- Escribe en `Descargas/Optimizer-OGG-Compressed`.
- Todo el procesamiento se realiza localmente en el dispositivo.

## Criterio de seguridad

La inspección nativa recorre los paquetes Ogg, comprueba los CRC de página y verifica que el primer paquete sea una cabecera Vorbis y que exista un único stream lógico. OptiVorbis vuelve a analizar el flujo durante la optimización. La salida se inspecciona otra vez antes de aceptarse.

Esta validación estructural **no sustituye todavía una comparación PCM independiente**. Para certificar la equivalencia de muestras, se debe decodificar el original y el resultado con un decodificador independiente y comparar los datos PCM, además de probar reproducción y loop points en los motores de destino.

## Compilación

Requiere JDK 17, Android SDK/NDK y Rust. La CI compila para `arm64-v8a` y `x86_64`.

```bash
gradle --no-daemon assembleDebug
```

## Dependencias open source

- OptiVorbis 0.3.2: licencia BSD 3-Clause elegida entre las opciones duales del proyecto.
- RustAudio/ogg 0.9.2: lector de contenedores Ogg, licencia BSD 3-Clause.
- JNI crate 0.21.

Los avisos y textos de licencia se incluyen en `THIRD_PARTY_NOTICES.md` y en los assets de la aplicación.
