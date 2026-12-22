# Optimizer-OGG

Aplicación Android para optimizar archivos Ogg Vorbis en dos modos: **Lossless** (sin recodificar) e **Inteligente** (recodificación Vorbis automática y conservadora).

## Qué hace

- Busca recursivamente archivos `.ogg`, `.oga` y `.opus` en varias carpetas.
- Identifica el contenido por los paquetes Ogg/Vorbis, no por la extensión.
- Usa **OptiVorbis 0.3.2** para optimizar streams Vorbis compatibles.
- No convierte Opus ni otros códecs a Vorbis.
- En modo Inteligente puede volver a codificar Vorbis mediante un perfil VBR interno seleccionado automáticamente según el bitrate medio de origen; el usuario no elige niveles.
- Conserva explícitamente el vendor string y todos los campos de comentarios Vorbis.
- Rechaza contenedores Ogg con varios streams lógicos, porque OptiVorbis no copia los streams no Vorbis.
- Verifica los CRC de las páginas Ogg durante la inspección.
- Si el archivo no es compatible, está dañado, falla la optimización o el candidato no supera la validación, copia el original.
- En modo Inteligente vuelve a decodificar la salida y compara frecuencia, canales, duración en muestras, vendor y comentarios antes de aceptarla.
- Si la salida no es más pequeña o no supera las comprobaciones, conserva el original.
- Mantiene intactas las carpetas de origen y procesa los archivos secuencialmente.
- Escribe en `Descargas/Optimizer-OGG-Compressed`.
- Todo el procesamiento se realiza localmente en el dispositivo.

## Criterio de seguridad

La inspección nativa recorre los paquetes Ogg, comprueba los CRC de página y verifica que el primer paquete sea una cabecera Vorbis y que exista un único stream lógico. OptiVorbis vuelve a analizar el flujo durante la optimización. La salida se inspecciona otra vez antes de aceptarse.

La recodificación Inteligente es **con pérdida**: preserva la duración, canales, frecuencia y comentarios, pero no puede conservar las muestras PCM originales. La calidad se determina automáticamente a partir del bitrate medio de origen; los archivos ya compactos se conservan sin recodificar. La validación estructural y de duración no sustituye pruebas de escucha, reproducción y loop points en los motores de destino.

## Compilación

Requiere JDK 17, Android SDK/NDK y Rust. La CI compila para `arm64-v8a` y `x86_64`.

```bash
gradle --no-daemon assembleDebug
```

## Dependencias open source

- OptiVorbis 0.3.2: licencia BSD 3-Clause elegida entre las opciones duales del proyecto.
- RustAudio/ogg 0.9.2: lector de contenedores Ogg, licencia BSD 3-Clause.
- JNI crate 0.21.
- Lewton 0.10.2: decodificador Vorbis puro Rust (MIT/Apache-2.0).
- OxiVorbis 0.1.0: codificador Vorbis puro Rust compatible a nivel de paquetes con libvorbis 1.3.7 (Apache-2.0, con avisos BSD-3-Clause de Xiph).

Los avisos y textos de licencia se incluyen en `THIRD_PARTY_NOTICES.md` y en los assets de la aplicación.
