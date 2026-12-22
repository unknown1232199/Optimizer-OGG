package com.unknown.optimizerogg

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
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
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val folders = linkedMapOf<String, Uri>()
    private var audioFiles: List<AudioItem> = emptyList()
    private var working = false
    private lateinit var folderStatus: TextView
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var progress: ProgressBar
    private lateinit var scanButton: Button
    private lateinit var runButton: Button

    private data class AudioItem(val uri: Uri, val name: String, val size: Long)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        refreshFolderStatus()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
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
            text = value
            isAllCaps = false
            textSize = 13f
            setTextColor(foreground)
            setTypeface(null, Typeface.BOLD)
            background = bg(color, 14)
            minHeight = dp(50)
            stateListAnimator = null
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
        content.addView(text("Optimización de audio con calidad automática.", 14f, 0xFF9EABC0.toInt()).apply {
            setPadding(0, 0, 0, dp(22))
        })

        val folderCard = card()
        folderCard.addView(label("01  /  CARPETAS DE ORIGEN"))
        folderStatus = text("Todavía no elegiste carpetas.", 14f, Color.WHITE, true).apply {
            setPadding(0, dp(12), 0, dp(8))
        }
        folderCard.addView(folderStatus)
        folderCard.addView(button("AÑADIR CARPETA", 0xFF293B55.toInt()).apply {
            setOnClickListener { chooseFolder() }
        })
        folderCard.addView(button("QUITAR TODAS LAS CARPETAS", 0xFF293B55.toInt()).apply {
            setOnClickListener {
                folders.clear()
                audioFiles = emptyList()
                refreshFolderStatus()
                status.text = "Elegí al menos una carpeta"
                details.text = "Podés añadir varias carpetas. Se revisarán también sus subcarpetas."
                runButton.isEnabled = false
            }
        })
        content.addView(folderCard)

        val qualityCard = card()
        qualityCard.addView(label("02  /  CALIDAD DE AUDIO"))
        qualityCard.addView(text("Máxima calidad automática", 19f, Color.WHITE, true).apply {
            setPadding(0, dp(12), 0, dp(4))
        })
        qualityCard.addView(text("La aplicación utiliza el nivel de calidad más alto del codificador (Q10). No hay selector manual. Si el resultado no reduce el tamaño, conserva el archivo original.", 13f, 0xFF9EABC0.toInt()))
        content.addView(qualityCard)

        val result = card()
        result.addView(label("03  /  RESULTADOS"))
        status = text("Esperando carpetas…", 16f, Color.WHITE, true).apply {
            setPadding(0, dp(12), 0, dp(4))
        }
        details = text("Elegí las carpetas donde están tus archivos OGG, OGA u OPUS.", 13f, 0xFF9EABC0.toInt())
        result.addView(status)
        result.addView(details)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF73D5B2.toInt())
        }
        result.addView(progress)
        content.addView(result)

        scanButton = button("BUSCAR AUDIOS EN LAS CARPETAS", 0xFF293B55.toInt()).apply {
            setOnClickListener { if (!working) scanFolders() }
        }
        content.addView(scanButton)
        runButton = button("OPTIMIZAR AUDIOS", 0xFF73D5B2.toInt(), 0xFF07130F.toInt()).apply {
            isEnabled = false
            setOnClickListener { optimizeAll() }
        }
        content.addView(runButton)
        content.addView(text("SALIDA: DESCARGAS/OPTIMIZER-OGG-COMPRESSED · ORIGINALES INTACTOS", 10f, 0xFF65748A.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, 0)
        })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }

    private fun chooseFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_FOLDER)
    }

    @Deprecated("Deprecated by Android, retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_FOLDER || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        try {
            contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            status.text = "No se pudo guardar el permiso de la carpeta"
        }
        folders[uri.toString()] = uri
        audioFiles = emptyList()
        refreshFolderStatus()
        status.text = "Carpeta añadida"
        details.text = "Podés añadir más carpetas o buscar los audios."
        runButton.isEnabled = false
    }

    private fun refreshFolderStatus() {
        folderStatus.text = when (folders.size) {
            0 -> "Todavía no elegiste carpetas."
            1 -> "1 carpeta seleccionada"
            else -> "${folders.size} carpetas seleccionadas"
        }
    }

    private fun scanFolders() {
        if (folders.isEmpty()) {
            status.text = "Primero elegí una carpeta"
            return
        }
        working = true
        scanButton.isEnabled = false
        runButton.isEnabled = false
        status.text = "Buscando archivos…"
        details.text = "Revisando las carpetas seleccionadas y sus subcarpetas."
        val roots = folders.values.toList()
        executor.execute {
            val found = ArrayList<AudioItem>()
            roots.forEach { rootUri ->
                try {
                    val root = DocumentFile.fromTreeUri(this, rootUri) ?: return@forEach
                    val stack = ArrayDeque<DocumentFile>()
                    stack.add(root)
                    while (stack.isNotEmpty()) {
                        val dir = stack.removeLast()
                        dir.listFiles().forEach { file ->
                            if (file.isDirectory) stack.add(file)
                            else if (file.isFile) {
                                val name = file.name ?: ""
                                val ext = name.substringAfterLast('.', "").lowercase()
                                if (ext in setOf("ogg", "oga", "opus")) {
                                    found.add(AudioItem(file.uri, name, file.length()))
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Ignore folders that Android no longer grants access to.
                }
            }
            runOnUiThread {
                working = false
                audioFiles = found.distinctBy { it.uri.toString() }
                scanButton.isEnabled = true
                status.text = if (audioFiles.isEmpty()) "No se encontraron audios compatibles" else "${audioFiles.size} audios encontrados"
                details.text = if (audioFiles.isEmpty())
                    "Revisá que las carpetas contengan archivos OGG, OGA u OPUS y que el permiso siga vigente."
                else
                    "Listos para optimizar. Los resultados se guardarán en Descargas/Optimizer-OGG-Compressed."
                runButton.isEnabled = audioFiles.isNotEmpty()
            }
        }
    }

    private fun optimizeAll() {
        if (working || audioFiles.isEmpty()) return
        working = true
        runButton.isEnabled = false
        scanButton.isEnabled = false
        progress.visibility = View.VISIBLE
        progress.progress = 0
        val snapshot = audioFiles.toList()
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
                        if (!OggCompressor.compress(input, encoded, 10))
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

    companion object { private const val REQUEST_FOLDER = 4103 }
}
