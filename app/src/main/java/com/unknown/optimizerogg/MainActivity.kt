package com.unknown.optimizerogg

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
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
import java.util.ArrayDeque
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val folders = linkedMapOf<String, Uri>()
    private var audioFiles: List<AudioItem> = emptyList()
    private var working = false
    private lateinit var folderStatus: TextView
    private lateinit var folderList: TextView
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var progress: ProgressBar
    private lateinit var scanButton: Button
    private lateinit var runButton: Button
    private lateinit var copyReportButton: Button
    private lateinit var modeButton: Button
    private lateinit var modeDescription: TextView
    private var smartMode = true
    private var lastReport = ""

    private data class AudioItem(val uri: Uri, val name: String, val relativePath: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoreFolders()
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
        content.addView(text("Optimización inteligente de audio OGG.", 14f, 0xFF9EABC0.toInt()).apply {
            setPadding(0, 0, 0, dp(22))
        })

        val foldersCard = card()
        foldersCard.addView(label("01  /  CARPETAS DE ORIGEN"))
        folderStatus = text("Todavía no elegiste carpetas.", 14f, Color.WHITE, true).apply {
            setPadding(0, dp(12), 0, dp(8))
        }
        foldersCard.addView(folderStatus)
        folderList = text("", 12f, 0xFF9EABC0.toInt()).apply { setPadding(0, 0, 0, dp(8)) }
        foldersCard.addView(folderList)
        foldersCard.addView(button("AÑADIR CARPETA", 0xFF293B55.toInt()).apply {
            setOnClickListener { chooseFolder() }
        })
        foldersCard.addView(button("QUITAR TODAS LAS CARPETAS", 0xFF293B55.toInt()).apply {
            setOnClickListener {
                folders.values.forEach { uri ->
                    try {
                        contentResolver.releasePersistableUriPermission(uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    } catch (_: Exception) { }
                }
                folders.clear()
                saveFolders()
                audioFiles = emptyList()
                refreshFolderStatus()
                status.text = "Elegí al menos una carpeta"
                details.text = "Podés añadir varias carpetas. Se revisarán también sus subcarpetas."
                runButton.isEnabled = false
            }
        })
        content.addView(foldersCard)

        val qualityCard = card()
        qualityCard.addView(label("02  /  CALIDAD DE AUDIO"))
        qualityCard.addView(text("Modo de optimización", 19f, Color.WHITE, true).apply {
            setPadding(0, dp(12), 0, dp(4))
        })
        modeDescription = text(
            "OptiVorbis reorganiza el flujo Vorbis sin volver a codificar el sonido. Opus y formatos no compatibles se conservan intactos.",
            13f, 0xFF9EABC0.toInt())
        qualityCard.addView(modeDescription)
        modeButton = button("MODO: LOSSLESS", 0xFF293B55.toInt())
        modeButton.setOnClickListener {
            smartMode = !smartMode
            updateModeUi()
        }
        qualityCard.addView(modeButton)
        content.addView(qualityCard)

        val resultCard = card()
        resultCard.addView(label("03  /  RESULTADOS"))
        status = text("Esperando carpetas…", 16f, Color.WHITE, true).apply {
            setPadding(0, dp(12), 0, dp(4))
        }
        details = text("Elegí las carpetas donde están tus archivos OGG, OGA u OPUS.", 13f, 0xFF9EABC0.toInt())
        resultCard.addView(status)
        resultCard.addView(details)
        copyReportButton = button("COPIAR INFORME COMPLETO", 0xFF293B55.toInt()).apply {
            isEnabled = false
            setOnClickListener {
                if (lastReport.isNotBlank()) {
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Optimizer-OGG report", lastReport))
                    Toast.makeText(this@MainActivity, "Informe copiado al portapapeles", Toast.LENGTH_SHORT).show()
                }
            }
        }
        resultCard.addView(copyReportButton)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF73D5B2.toInt())
        }
        resultCard.addView(progress)
        content.addView(resultCard)

        scanButton = button("BUSCAR AUDIOS EN LAS CARPETAS", 0xFF293B55.toInt()).apply {
            setOnClickListener { if (!working) scanFolders() }
        }
        content.addView(scanButton)
        runButton = button("OPTIMIZAR AUDIOS", 0xFF73D5B2.toInt(), 0xFF07130F.toInt()).apply {
            isEnabled = false
            setOnClickListener { optimizeAll() }
        }
        content.addView(runButton)
        content.addView(text("SALIDA: DESCARGAS/OPTIMIZER-OGG-COMPRESSED · ORIGINALES INTACTOS",
            10f, 0xFF65748A.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, 0)
        })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }

    private fun updateModeUi() {
        modeButton.text = if (smartMode) "MODO: INTELIGENTE" else "MODO: LOSSLESS"
        modeDescription.text = if (smartMode)
            "Analiza cada OGG y decide automáticamente si conviene recodificarlo. Si ya está compacto, falla la validación o no hay ahorro, conserva el original. No hay niveles manuales."
        else
            "OptiVorbis reorganiza el flujo Vorbis sin volver a codificar el sonido. Conserva la calidad original. Opus y formatos no compatibles se mantienen intactos."
    }

    private fun chooseFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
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
            return
        }
        folders[uri.toString()] = uri
        saveFolders()
        audioFiles = emptyList()
        refreshFolderStatus()
        status.text = "Carpeta añadida"
        details.text = "Podés añadir más carpetas o buscar los audios."
        runButton.isEnabled = false
    }

    private fun restoreFolders() {
        val saved = getSharedPreferences(PREFS, MODE_PRIVATE).getStringSet(KEY_FOLDERS, emptySet()).orEmpty()
        saved.forEach { value ->
            val uri = Uri.parse(value)
            try {
                contentResolver.takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                folders[value] = uri
            } catch (_: Exception) { }
        }
        saveFolders()
    }

    private fun saveFolders() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putStringSet(KEY_FOLDERS, folders.keys.toSet()).apply()
    }

    private fun refreshFolderStatus() {
        folderStatus.text = when (folders.size) {
            0 -> "Todavía no elegiste carpetas."
            1 -> "1 carpeta seleccionada"
            else -> "${folders.size} carpetas seleccionadas"
        }
        folderList.text = folders.values.mapIndexed { index, uri ->
            DocumentFile.fromTreeUri(this, uri)?.name ?: "Carpeta ${index + 1}"
        }.joinToString("\n") { "• $it" }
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
            roots.forEachIndexed { rootIndex, rootUri ->
                try {
                    val root = DocumentFile.fromTreeUri(this, rootUri) ?: return@forEachIndexed
                    val rootLabel = root.name ?: "Folder-${rootIndex + 1}"
                    val rootName = safePathPart("$rootLabel-${uriKey(rootUri)}")
                    val stack = ArrayDeque<Pair<DocumentFile, String>>()
                    stack.add(root to "")
                    while (stack.isNotEmpty()) {
                        val (directory, parentPath) = stack.removeLast()
                        directory.listFiles().forEach { file ->
                            val name = file.name ?: return@forEach
                            if (file.isDirectory) {
                                val child = listOf(parentPath, safePathPart(name))
                                    .filter { it.isNotBlank() }.joinToString("/")
                                stack.add(file to child)
                            } else if (file.isFile &&
                                name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS) {
                                found.add(AudioItem(file.uri, name,
                                    listOf(rootName, parentPath).filter { it.isNotBlank() }.joinToString("/")))
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Keep scanning the other selected folders if one provider fails.
                }
            }
            runOnUiThread {
                working = false
                audioFiles = found.distinctBy { it.uri.toString() }
                scanButton.isEnabled = true
                status.text = if (audioFiles.isEmpty()) "No se encontraron audios compatibles"
                    else "${audioFiles.size} audios encontrados"
                details.text = if (audioFiles.isEmpty())
                    "Revisá que las carpetas contengan archivos OGG, OGA u OPUS y que el permiso siga vigente."
                else "Se conservará la estructura de cada carpeta y sus subcarpetas."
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
        val selectedSmartMode = smartMode
        modeButton.isEnabled = false
        executor.execute {
            var optimized = 0
            var copied = 0
            var errors = 0
            var nativeFailures = 0
            var rejectedCandidates = 0
            var before = 0L
            var after = 0L
            val reportLines = ArrayList<String>()
            snapshot.forEachIndexed { index, item ->
                try {
                    val input = File.createTempFile("ogg_input_", ".tmp", cacheDir)
                    val candidate = File.createTempFile("ogg_candidate_", ".ogg", cacheDir)
                    try {
                        contentResolver.openInputStream(item.uri)?.use { stream ->
                            input.outputStream().buffered().use { out -> stream.copyTo(out, 64 * 1024) }
                        } ?: error("No se pudo leer el archivo")
                        val inspection = try { NativeOptiVorbis.inspect(input.absolutePath) }
                            catch (_: UnsatisfiedLinkError) { NativeOptiVorbis.STATUS_NATIVE_UNAVAILABLE }
                        val eligible = inspection == NativeOptiVorbis.STATUS_OK
                        val nativeResult = if (eligible) {
                            try { if (selectedSmartMode) NativeOptiVorbis.runSmart(input.absolutePath, candidate.absolutePath) else NativeOptiVorbis.run(input.absolutePath, candidate.absolutePath) }
                            catch (_: UnsatisfiedLinkError) { NativeOptiVorbis.STATUS_NATIVE_UNAVAILABLE }
                        } else inspection
                        val candidateValid = nativeResult == NativeOptiVorbis.STATUS_OK &&
                            candidate.isFile && candidate.length() > 0L &&
                            (try { NativeOptiVorbis.inspect(candidate.absolutePath) == NativeOptiVorbis.STATUS_OK }
                            catch (_: UnsatisfiedLinkError) { false })
                        val useCandidate = candidateValid && candidate.length() < input.length()
                        val chosen = if (useCandidate) candidate else input
                        val outcome = when {
                            useCandidate -> { optimized++; "OPTIMIZADO" }
                            candidateValid -> { copied++; "CONSERVADO (sin ahorro de tamaño)" }
                            !eligible -> { copied++; "CONSERVADO (${NativeOptiVorbis.statusText(inspection)})" }
                            nativeResult == -7 -> { copied++; "CONSERVADO (el análisis automático no encontró una recodificación conveniente)" }
                            nativeResult != NativeOptiVorbis.STATUS_OK -> {
                                copied++; nativeFailures++
                                "CONSERVADO (falló el procesamiento: ${NativeOptiVorbis.statusText(nativeResult)})"
                            }
                            else -> {
                                copied++; rejectedCandidates++
                                "CONSERVADO (salida rechazada por validación)"
                            }
                        }
                        before += input.length()
                        after += chosen.length()
                        saveToOutput(item.name, item.relativePath, chosen)
                        val delta = input.length() - chosen.length()
                        val codecLabel = if (inspection == NativeOptiVorbis.STATUS_OK) "Ogg Vorbis (un stream)"
                            else NativeOptiVorbis.statusText(inspection)
                        reportLines.add("Archivo: " + item.name + "\nCódec/elegibilidad: " + codecLabel +
                            "\nModo: " + (if (selectedSmartMode) "Inteligente" else "Lossless") + "\nResultado: " + outcome + "\nOriginal: " + formatBytes(input.length()) +
                            " | Salida: " + formatBytes(chosen.length()) + " | Ahorro: " + formatBytes(delta))
                    } finally {
                        input.delete()
                        candidate.delete()
                    }
                } catch (e: Exception) {
                    errors++
                    reportLines.add("Archivo: " + item.name + "\nResultado: ERROR\nDetalle: " + (e.message ?: "error desconocido"))
                }
                val done = index + 1
                runOnUiThread {
                    progress.progress = done * 100 / snapshot.size.coerceAtLeast(1)
                    status.text = "Procesando $done / ${snapshot.size}"
                }
            }
            val saved = (before - after).coerceAtLeast(0L)
            runOnUiThread {
                working = false
                status.text = "Procesamiento finalizado"
                val percent = if (before > 0L) saved * 100.0 / before else 0.0
                lastReport = listOf(
                    "OPTIMIZER-OGG - INFORME DE PROCESAMIENTO",
                    "Modo: " + (if (selectedSmartMode) "Inteligente" else "Lossless"),
                    "Archivos: " + snapshot.size,
                    "Optimizados: " + optimized,
                    "Conservados: " + copied,
                    "Errores de archivo: " + errors,
                    "Fallos de procesamiento: " + nativeFailures,
                    "Salidas rechazadas: " + rejectedCandidates,
                    "Original: " + formatBytes(before),
                    "Salida: " + formatBytes(after),
                    "Ahorro: " + formatBytes(saved) + " (" + "%.2f".format(percent) + "%)",
                    "Destino: Descargas/Optimizer-OGG-Compressed",
                    "",
                    "DETALLE POR ARCHIVO",
                    reportLines.joinToString("\n\n")
                ).joinToString("\n")
                details.text = "Optimizados: $optimized\nConservados: $copied\nErrores de archivo: $errors\nFallos de OptiVorbis: $nativeFailures\nSalidas rechazadas: $rejectedCandidates\nOriginal: ${formatBytes(before)}\nSalida: ${formatBytes(after)}\nAhorrado: ${formatBytes(saved)} (" + "%.2f".format(percent) + "%)\n\nEl informe completo incluye el códec detectado y el resultado individual de cada archivo. Tocá COPIAR INFORME COMPLETO para compartirlo.\n\nDescargas/Optimizer-OGG-Compressed"
                copyReportButton.isEnabled = lastReport.isNotBlank()
                progress.visibility = View.GONE
                scanButton.isEnabled = true
                modeButton.isEnabled = true
                runButton.isEnabled = audioFiles.isNotEmpty()
            }
        }
    }

    private fun saveToOutput(name: String, relativePath: String, source: File) {
        val relative = (Environment.DIRECTORY_DOWNLOADS +
            "/Optimizer-OGG-Compressed/" + relativePath.trim('/') + "/")
        val mime = if (name.endsWith(".opus", true)) "audio/opus" else "audio/ogg"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("No se pudo crear el archivo de salida")
            try {
                contentResolver.openOutputStream(uri, "w")?.use { output ->
                    source.inputStream().buffered().use { it.copyTo(output, 64 * 1024) }
                } ?: error("No se pudo escribir el archivo")
                val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                contentResolver.update(uri, ready, null, null)
            } catch (e: Exception) {
                contentResolver.delete(uri, null, null)
                throw e
            }
        } else {
            val directory = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                "Optimizer-OGG-Compressed/$relativePath")
            if (!directory.exists() && !directory.mkdirs()) error("No se pudo crear la carpeta")
            val destination = uniqueFile(File(directory, name))
            source.inputStream().buffered().use { input ->
                destination.outputStream().buffered().use { output -> input.copyTo(output, 64 * 1024) }
            }
        }
    }

    private fun uniqueFile(file: File): File {
        if (!file.exists()) return file
        var index = 2
        while (true) {
            val candidate = File(file.parentFile, "${file.nameWithoutExtension} ($index).${file.extension}")
            if (!candidate.exists()) return candidate
            index++
        }
    }

    private fun uriKey(uri: Uri) = Integer.toUnsignedString(uri.toString().hashCode(), 16)
    private fun safePathPart(value: String) =
        value.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "Folder" }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_FOLDER = 4103
        private const val PREFS = "optimizer_ogg"
        private const val KEY_FOLDERS = "selected_folders"
        private val AUDIO_EXTENSIONS = setOf("ogg", "oga", "opus")
    }
}
