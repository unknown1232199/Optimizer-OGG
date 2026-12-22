# Optimizer OGG

Android app for batch OGG audio compression.

- Recursively scans `.ogg`, `.oga` and `.opus` files.
- Re-encodes audio to Ogg Vorbis with an adjustable quality level from 0 to 10.
- Default quality is Q5, intended as a high-quality size/quality balance.
- Keeps the selected source folder untouched.
- Writes to `Optimizer-OGG-Compressed`, preserving subfolders and filenames.
- If the encoded result is not smaller, copies the original bytes instead.
- Processes files sequentially using temporary files and 64 KB copy buffers.
- All processing happens locally on the device.

**Important:** re-encoding is lossy. It is not mathematically identical to the source. Lower quality values usually create smaller files but introduce more audible changes. Keep your originals.

Build with JDK 17 and Gradle:
```bash
gradle --no-daemon assembleDebug
```

App version: 2.0.0 — redesigned interface and Vorbis re-encoding compression.
