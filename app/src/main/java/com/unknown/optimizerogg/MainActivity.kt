package com.unknown.optimizerogg

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var progress: ProgressBar
    private lateinit var scanButton: Button
    private lateinit var runButton: Button
    private lateinit var qualityLabel: TextView
    private var quality = 5
    private var audioFiles: List<AudioItem> = emptyList()
    private var working = false

    private data class AudioItem(val uri: Uri, val name: String, val size: Long)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        if (hasAudioPermission()) scanAutomatically() else requestAudioPermission()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
        }
    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(16), dp(18), dp(16))
        background = bg(0xFF171F2D.toInt(), 18)
    }
    private fun label(value: String) = text(value, 10f, 0xFF73D5B2.toInt(), true)
    private fun button(value: String, color: Int, foreground: Int = Color.WHITE) =
        Button(this).apply {
            text = value; isAllCaps = false; textSize = 13f
            setTextColor(foreground); setTypeface(null, Typeface.BOLD)
            background = bg(color, 14); minHeight = dp(50); stateListAnimator = null
        }

    private fun buildUi() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(26), dp(20), dp(28))
            background = bg(0xFF0D121B.toInt(), 0)
        }
        content.addView(text("AUDIO TOOLS  /  ANDROID", 11f, 0xFF91A4C4.toInt(), true))
        content.addView(text("OGG\nOptimizer", 34f, Color.WHITE, true).apply {
            setPadding(0, dp(12), 0, dp(6))
        })
        content.addView(text("Busca y optimiza automáticamente tus audios OGG, OGA y OPUS.", 14f, 0xFF9EABC0.toInt()).apply {
            setPadding(0, 0, 0, dp(22))
        })

        val scan = card()
        scan.addView(label("01  /  BÚSQUEDA AUTOMÁTICA"))
        status = text("Buscando archivos de audio…", 16f, Color.WHITE, true).apply {
            setPadding(0, dp(12), 0, dp(4))
        }
        details = text("No tenés que elegir ninguna carpeta. Se buscan audios accesibles del almacenamiento.", 13f, 0xFF9EABC0.toInt())
        scan.addView(status)
        scan.addView(details)
        scanButton = button("VOLVER A BUSCAR", 0xFF293B55.toInt()).apply {
            setOnClickListener { if (!working) scanAutomatically() }
        }
        scan.addView(scanButton)
        content.addView(scan)

        val settings = card().apply { setPadding(dp(18), dp(16), dp(18), dp(14)) }
        settings.addView(label("02  /  NIVEL DE COMPRESIÓN"))
        qualityLabel = text("Calidad alta · Q5", 19f, Color.WHITE, true).apply {
            setPadding(0, dp(12), 0, dp(4))
        }
        settings.addView(qualityLabel)
        settings.addView(SeekBar(this).apply {
            max = 10; progress = 5
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF73D5B2.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(0xFF73D5B2.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seek: SeekBar?, value: Int, fromUser: Boolean) {
                    quality = value
                    qualityLabel.text = when (value) {
                        0, 1, 2 -> "Compresión fuerte · Q$value"
                        3, 4 -> "Más compacto · Q$value"
                        5, 6, 7 -> "Calidad alta · Q$value"
                        else -> "Calidad máxima · Q$value"
                    }
                }
                override fun onStartTrackingTouch(seek: SeekBar?) {}
                override fun onStopTrackingTouch(seek: SeekBar?) {}
            })
        })
        settings.addView(text("MENOR TAMAÑO                                      MAYOR CALIDAD", 9f, 0xFF77869D.toInt()))
        settings.addView(text("Q5 recomendado. La recompresión Vorbis puede reducir la calidad de audio.", 12f, 0xFF9EABC0.toInt()).apply {
            setPadding(0, dp(8), 0, 0)
        })
        content.addView(settings)

        val result = card()
        result.addView(label("03  /  PROGRESO"))
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; visibility = View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF73D5B2.toInt())
        }
        result.addView(progress)
        content.addView(result)

        runButton = button("OPTIMIZAR AUDIOS ENCONTRADOS", 0xFF73D5B2.toInt(), 0xFF07130F.toInt()).apply {
            isEnabled = false
            setOnClickListener { optimizeAll() }
        }
        content.addView(runButton)
        content.addView(text("PROCESAMIENTO LOCAL · LOS ORIGINALES SE CONSERVAN", 10f, 0xFF65748A.toInt()).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(20), 0, 0)
        })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }

    private fun requiredPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasAudioPermission(): Boolean =
        Build.VERSION.SDK_INT < 23 || checkSelfPermission(requiredPermission()) == PackageManager.PERMISSION_GRANTED

    private fun requestAudioPermission() {
        if (Build.VERSION.SDK_INT < 23) return
        requestPermissions(arrayOf(requiredPermission()), REQUEST_AUDIO)
        status.text = "Se necesita permiso para leer tus audios"
        details.text = "Aceptá el permiso de música y audio para que la búsqueda automática funcione."
        runButton.isEnabled = false
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_AUDIO) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) scanAutomatically()
        else {
            status.text = "Permiso no concedido"
            details.text = "Sin acceso a música y audio Android no permite localizar los archivos."
        }
    }

    private fun scanAutomatically() {
        if (!hasAudioPermission()) {
            requestAudioPermission()
            return
        }
        scanButton.isEnabled = false
        runButton.isEnabled = false
        status.text = "Buscando audios…"
        details.text = "Revisando el almacenamiento compartido."
        executor.execute {
            val found = queryAudioFiles()
            runOnUiThread {
                audioFiles = found
                scanButton.isEnabled = true
                status.text = if (found.isEmpty()) "No se encontraron archivos compatibles" else "${found.size} audios encontrados"
                details.text = if (found.isEmpty())
                    "No hay archivos OGG, OGA u OPUS disponibles para optimizar."
                else
                    "Se detectaron ${found.size} archivos. Los resultados se guardarán en Descargas/Optimizer-OGG-Compressed."
                runButton.isEnabled = found.isNotEmpty() && !working
            }
        }
    }

    private fun queryAudioFiles(): List<AudioItem> {
        val result = ArrayList<AudioItem>()
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE
        )
        val selection = "(${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? OR " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? OR " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?)"
        val args = arrayOf("%.ogg", "%.oga", "%.opus")
        contentResolver.query(collection, projection, selection, args, "${MediaStore.MediaColumns.DISPLAY_NAME} ASC")?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameCol) ?: continue
                val id = cursor.getLong(idCol)
                val size = if (cursor.isNull(sizeCol)) 0L else cursor.getLong(sizeCol)
                result.add(AudioItem(Uri.withAppendedPath(collection, id.toString()), name, size))
            }
        }
        return result
    }

    private fun optimizeAll() {
        if (working || audioFiles.isEmpty()) return
        working = true
        runButton.isEnabled = false
        scanButton.isEnabled = false
        progress.visibility = View.VISIBLE
        progress.progress = 0
        val snapshot = audioFiles.toList()
        val selectedQuality = quality
        executor.execute {
            var reduced = 0
            var unchanged = 0
            var errors = 0
            var before = 0L
            var after = 0L
            snapshot.forEachIndexed { index, item ->
                try {
                    val input = File.createTempFile("ogg_input_", ".tmp", cacheDir)
                    val encoded = File.createTempFile("ogg_output_", ".ogg", cacheDir)
                    try {
                        contentResolver.openInputStream(item.uri)?.use { stream ->
                            input.outputStream().buffered().use { out -> stream.copyTo(out, 64 * 1024) }
                        } ?: error("No se pudo leer ${item.name}")
                        if (!OggCompressor.compress(input, encoded, selectedQuality))
                            error("FFmpeg no pudo codificar ${item.name}")
                        val useEncoded = encoded.length() > 0L && encoded.length() < input.length()
                        val chosen = if (useEncoded) encoded else input
                        if (useEncoded) reduced++ else unchanged++
                        before += input.length()
                        after += chosen.length()
                        saveToOutput(item.name, chosen)
                    } finally {
                        input.delete()
                        encoded.delete()
                    }
                } catch (_: Exception) {
                    errors++
                }
                val done = index + 1
                runOnUiThread {
                    progress.progress = done * 100 / snapshot.size.coerceAtLeast(1)
                    status.text = "Optimizando $done / ${snapshot.size}"
                }
            }
            val saved = (before - after).coerceAtLeast(0L)
            runOnUiThread {
                working = false
                status.text = "Optimización finalizada"
                details.text = "Reducidos: $reduced\nSin reducción: $unchanged\nErrores: $errors\nOriginal: ${formatBytes(before)}\nSalida: ${formatBytes(after)}\nAhorrado: ${formatBytes(saved)}\n\nDescargas/Optimizer-OGG-Compressed"
                progress.visibility = View.GONE
                scanButton.isEnabled = true
                runButton.isEnabled = audioFiles.isNotEmpty()
            }
        }
    }

    private fun saveToOutput(originalName: String, source: File) {
        val base = originalName.substringBeforeLast('.', originalName).ifBlank { "audio" }
        val outputName = "$base-optimized.ogg"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, outputName)
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/ogg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Optimizer-OGG-Compressed")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("No se pudo crear el archivo de salida")
            try {
                contentResolver.openOutputStream(uri, "w")?.use { output ->
                    source.inputStream().buffered().use { input -> input.copyTo(output, 64 * 1024) }
                } ?: error("No se pudo escribir el archivo de salida")
                val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                contentResolver.update(uri, ready, null, null)
            } catch (e: Exception) {
                contentResolver.delete(uri, null, null)
                throw e
            }
        } else {
            val directory = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Optimizer-OGG-Compressed")
            if (!directory.exists() && !directory.mkdirs()) error("No se pudo crear la carpeta de salida")
            val destination = File(directory, outputName)
            source.inputStream().buffered().use { input ->
                destination.outputStream().buffered().use { output -> input.copyTo(output, 64 * 1024) }
            }
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }

    companion object { private const val REQUEST_AUDIO = 4103 }
}
