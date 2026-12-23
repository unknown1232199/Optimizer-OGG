package com.unknown.optimizerogg

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.app.PendingIntent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import java.util.ArrayDeque
import java.util.concurrent.Executors
import java.util.concurrent.Callable

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val fileWorkers = Executors.newFixedThreadPool(5)
    private val updateExecutor = Executors.newSingleThreadExecutor()
    private val updateHandler = Handler(Looper.getMainLooper())
    private var updateChecksActive = false
    private val updateCheckTask = object : Runnable {
        override fun run() {
            if (!updateChecksActive) return
            checkForNewCommit()
            updateHandler.postDelayed(this, UPDATE_CHECK_INTERVAL_MS)
        }
    }
    private var discoveredFolders: List<String> = emptyList()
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
    private data class FileResult(val optimized: Boolean, val copied: Boolean, val fallbackUsed: Boolean, val warning: String?, val before: Long, val after: Long, val report: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoreFolders()
        buildUi()
        refreshFolderStatus()
        createUpdateNotificationChannel()
        requestNotificationPermissionIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        if (!updateChecksActive) {
            updateChecksActive = true
            checkForNewCommit()
            updateHandler.postDelayed(updateCheckTask, UPDATE_CHECK_INTERVAL_MS)
        }
    }

    override fun onPause() {
        updateChecksActive = false
        updateHandler.removeCallbacks(updateCheckTask)
        super.onPause()
    }

    private fun createUpdateNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                UPDATE_CHANNEL_ID,
                "Actualizaciones de Optimizer OGG",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Avisos cuando hay un nuevo commit en GitHub."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
    }

    private fun checkForNewCommit() {
        updateExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(UPDATE_API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "Optimizer-OGG-Android")
                }
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return@execute
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val latest = JSONArray(response).optJSONObject(0) ?: return@execute
                val latestSha = latest.optString("sha")
                if (latestSha.isBlank() || latestSha == BuildConfig.GIT_COMMIT) return@execute
                val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
                if (prefs.getString(KEY_NOTIFIED_COMMIT, "") == latestSha) return@execute
                val commit = latest.optJSONObject("commit")
                val message = commit?.optString("message").orEmpty()
                    .lineSequence().firstOrNull().orEmpty().ifBlank { "Hay cambios nuevos disponibles." }
                val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                if (Build.VERSION.SDK_INT < 33 ||
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    val openCommits = Intent(Intent.ACTION_VIEW, Uri.parse(UPDATE_COMMITS_URL))
                    val pending = PendingIntent.getActivity(
                        this, 0, openCommits,
                        PendingIntent.FLAG_UPDATE_CURRENT or
                            (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
                    )
                    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        Notification.Builder(this, UPDATE_CHANNEL_ID)
                    } else {
                        Notification.Builder(this)
                    }
                    val notification = builder
                        .setSmallIcon(android.R.drawable.stat_notify_sync)
                        .setContentTitle("Nueva actualización de Optimizer OGG")
                        .setContentText(message)
                        .setStyle(Notification.BigTextStyle().bigText("$message\\nCommit: ${latestSha.take(7)}"))
                        .setContentIntent(pending)
                        .setAutoCancel(true)
                        .build()
                    manager.notify(UPDATE_NOTIFICATION_ID, notification)
                    prefs.edit().putString(KEY_NOTIFIED_COMMIT, latestSha).apply()
                }
            } catch (_: Exception) {
                // Update checks are optional; offline use must remain unaffected.
            } finally {
                connection?.disconnect()
            }
        }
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
        details.text = "Revisando carpetas y subcarpetas, incluso las que estén vacías."
        val roots = folders.values.toList()
        executor.execute {
            val found = ArrayList<AudioItem>()
            val directories = linkedSetOf<String>()
            roots.forEachIndexed { rootIndex, rootUri ->
                try {
                    val root = DocumentFile.fromTreeUri(this, rootUri) ?: return@forEachIndexed
                    val rootLabel = root.name ?: "Folder-${rootIndex + 1}"
                    val rootName = safePathPart("$rootLabel-${uriKey(rootUri)}")
                    directories.add(rootName)
                    val stack = ArrayDeque<Pair<DocumentFile, String>>()
                    stack.add(root to rootName)
                    while (stack.isNotEmpty()) {
                        val (directory, currentPath) = stack.removeLast()
                        directory.listFiles().forEach { file ->
                            val name = file.name ?: return@forEach
                            if (file.isDirectory) {
                                val child = "$currentPath/${safePathPart(name)}"
                                directories.add(child)
                                stack.add(file to child)
                            } else if (file.isFile &&
                                name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS) {
                                found.add(AudioItem(file.uri, name, currentPath))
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
                discoveredFolders = directories.toList()
                scanButton.isEnabled = true
                status.text = if (audioFiles.isEmpty()) "No se encontraron audios compatibles"
                    else "${audioFiles.size} audios encontrados"
                details.text = if (audioFiles.isEmpty())
                    "No hay audios compatibles. Igual se conservará la estructura de carpetas al tocar OPTIMIZAR."
                else "Se conservará la estructura completa, incluidas las carpetas vacías."
                runButton.isEnabled = true
            }
        }
    }

    private fun optimizeAll() {
        if (working || (audioFiles.isEmpty() && discoveredFolders.isEmpty())) return
        working = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        runButton.isEnabled = false
        scanButton.isEnabled = false
        progress.visibility = View.VISIBLE
        progress.progress = 0
        val snapshot = audioFiles.toList()
        val folderSnapshot = discoveredFolders.toList()
        val selectedSmartMode = smartMode
        modeButton.isEnabled = false
        executor.execute {
            var optimized = 0
            var copied = 0
            var errors = 0
            var fallbackUsed = 0
            var safelyPreserved = 0
            var before = 0L
            var after = 0L
            val reportLines = ArrayList<String>()
            var completed = 0

            snapshot.chunked(5).forEach { batch ->
                val tasks = batch.map { item ->
                    fileWorkers.submit(Callable { processOne(item, selectedSmartMode) })
                }
                tasks.forEach { task ->
                    val result = try { task.get() } catch (e: Exception) {
                        FileResult(false, false, false, e.message ?: "fallo inesperado", 0L, 0L,
                            "Resultado: ERROR\nDetalle: ${e.message ?: "fallo inesperado"}")
                    }
                    if (result.optimized) optimized++
                    if (result.copied) copied++
                    if (result.fallbackUsed) fallbackUsed++
                    if (result.warning != null) safelyPreserved++
                    if (result.warning != null && result.before == 0L) errors++
                    before += result.before
                    after += result.after
                    reportLines.add(result.report)
                    completed++
                    runOnUiThread {
                        progress.progress = completed * 100 / (snapshot.size + folderSnapshot.size).coerceAtLeast(1)
                        status.text = "Procesando $completed / ${snapshot.size} audios (5 en paralelo)"
                    }
                }
            }

            val audioParentPaths = snapshot.map { it.relativePath }.toSet()
            val emptyFolders = folderSnapshot.filter { folder ->
                audioParentPaths.none { it == folder || it.startsWith("$folder/") }
            }
            var folderMarkers = 0
            var folderErrors = 0
            emptyFolders.forEach { folder ->
                try {
                    saveEmptyFolderMarker(folder)
                    folderMarkers++
                } catch (_: Exception) {
                    folderErrors++
                }
                completed++
                runOnUiThread {
                    progress.progress = completed * 100 / (snapshot.size + emptyFolders.size).coerceAtLeast(1)
                    status.text = "Creando carpetas vacías $folderMarkers / ${emptyFolders.size}"
                }
            }

            val saved = (before - after).coerceAtLeast(0L)
            runOnUiThread {
                working = false
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                status.text = "Procesamiento finalizado"
                val percent = if (before > 0L) saved * 100.0 / before else 0.0
                lastReport = listOf(
                    "OPTIMIZER-OGG - INFORME DE PROCESAMIENTO",
                    "Modo: " + (if (selectedSmartMode) "Inteligente" else "Lossless"),
                    "Paralelismo: hasta 5 archivos simultáneos",
                    "Archivos: " + snapshot.size,
                    "Optimizados: " + optimized,
                    "Conservados: " + copied,
                    "Reintentos Lossless: " + fallbackUsed,
                    "Conservados por seguridad con aviso: " + safelyPreserved,
                    "Errores reales: " + errors,
                    "Carpetas vacías creadas: " + folderMarkers,
                    "Errores al crear carpetas: " + folderErrors,
                    "Original: " + formatBytes(before),
                    "Salida: " + formatBytes(after),
                    "Ahorro: " + formatBytes(saved) + " (" + "%.2f".format(percent) + "%)",
                    "Destino: Descargas/Optimizer-OGG-Compressed",
                    "",
                    "DETALLE POR ARCHIVO",
                    if (reportLines.isEmpty()) "No se encontraron audios; se creó la estructura de carpetas." else reportLines.joinToString("\n\n")
                ).joinToString("\n")
                details.text = "Optimizados: $optimized\nConservados: $copied\nReintentos Lossless: $fallbackUsed\nConservados con aviso: $safelyPreserved\nErrores reales: $errors\nCarpetas vacías creadas: $folderMarkers\nErrores de carpetas: $folderErrors\nAhorrado: ${formatBytes(saved)} (${"%.2f".format(percent)}%)\n\nEl informe completo tiene el detalle de cada archivo."
                copyReportButton.isEnabled = lastReport.isNotBlank()
                progress.visibility = View.GONE
                scanButton.isEnabled = true
                modeButton.isEnabled = true
                runButton.isEnabled = audioFiles.isNotEmpty() || discoveredFolders.isNotEmpty()
            }
        }
    }

    private fun processOne(item: AudioItem, selectedSmartMode: Boolean): FileResult {
        var temporaryInput: File? = null
        var temporaryCandidate: File? = null
        try {
            val input = File.createTempFile("ogg_input_", ".tmp", cacheDir)
            temporaryInput = input
            contentResolver.openInputStream(item.uri)?.use { stream ->
                input.outputStream().buffered().use { out -> stream.copyTo(out, 64 * 1024) }
            } ?: error("No se pudo leer el archivo")
            val inspection = try { NativeOptiVorbis.inspect(input.absolutePath) }
                catch (_: UnsatisfiedLinkError) { NativeOptiVorbis.STATUS_NATIVE_UNAVAILABLE }
            if (inspection != NativeOptiVorbis.STATUS_OK) {
                saveToOutput(item.name, item.relativePath, input)
                return FileResult(false, true, false, null, input.length(), input.length(),
                    "Archivo: ${item.name}\nResultado: CONSERVADO (${NativeOptiVorbis.statusText(inspection)})\nOriginal intacto.")
            }

            var candidate = File.createTempFile("ogg_candidate_", ".ogg", cacheDir)
            temporaryCandidate = candidate
            var nativeResult = try {
                if (selectedSmartMode) NativeOptiVorbis.runSmart(input.absolutePath, candidate.absolutePath)
                else NativeOptiVorbis.run(input.absolutePath, candidate.absolutePath)
            } catch (_: UnsatisfiedLinkError) { NativeOptiVorbis.STATUS_NATIVE_UNAVAILABLE }

            var fallback = false
            if (selectedSmartMode && nativeResult != NativeOptiVorbis.STATUS_OK && nativeResult != -7) {
                candidate.delete()
                candidate = File.createTempFile("ogg_lossless_", ".ogg", cacheDir)
                temporaryCandidate = candidate
                nativeResult = try { NativeOptiVorbis.run(input.absolutePath, candidate.absolutePath) }
                    catch (_: UnsatisfiedLinkError) { NativeOptiVorbis.STATUS_NATIVE_UNAVAILABLE }
                fallback = nativeResult == NativeOptiVorbis.STATUS_OK
            }

            val candidateValid = nativeResult == NativeOptiVorbis.STATUS_OK &&
                candidate.isFile && candidate.length() > 0L &&
                (try { NativeOptiVorbis.inspect(candidate.absolutePath) == NativeOptiVorbis.STATUS_OK }
                catch (_: UnsatisfiedLinkError) { false })
            val useCandidate = candidateValid && candidate.length() < input.length()
            val chosen: File = if (useCandidate) candidate else input
            saveToOutput(item.name, item.relativePath, chosen)
            val before = input.length()
            val after = chosen.length()
            val warning = if (!candidateValid && nativeResult != -7) NativeOptiVorbis.statusText(nativeResult) else null
            val outcome = when {
                useCandidate && fallback -> "OPTIMIZADO (reintento Lossless)"
                useCandidate -> "OPTIMIZADO"
                candidateValid -> "CONSERVADO (sin ahorro de tamaño)"
                nativeResult == -7 -> "CONSERVADO (el modo Inteligente no encontró una mejora conveniente)"
                else -> "CONSERVADO POR SEGURIDAD (no se pudo procesar; original intacto)"
            }
            return FileResult(useCandidate, !useCandidate, fallback, warning, before, after,
                "Archivo: ${item.name}\nModo: ${if (selectedSmartMode) "Inteligente" else "Lossless"}\nResultado: $outcome\nOriginal: ${formatBytes(before)} | Salida: ${formatBytes(after)} | Ahorro: ${formatBytes(before - after)}" +
                    (warning?.let { "\nAviso: $it" } ?: ""))
        } catch (e: Exception) {
            val source = temporaryInput
            val size = source?.length() ?: 0L
            if (source != null && source.isFile) {
                try {
                    saveToOutput(item.name, item.relativePath, source)
                    return FileResult(false, true, false, e.message ?: "error inesperado", size, size,
                        "Archivo: ${item.name}\nResultado: CONSERVADO POR SEGURIDAD (original intacto)\nAviso: ${e.message ?: "error inesperado"}")
                } catch (_: Exception) { }
            }
            return FileResult(false, false, false, e.message ?: "error inesperado", size, 0L,
                "Archivo: ${item.name}\nResultado: ERROR\nDetalle: ${e.message ?: "error inesperado"}")
        } finally {
            temporaryInput?.delete()
            temporaryCandidate?.delete()
        }
    }

    private fun saveEmptyFolderMarker(relativePath: String) {
        val relative = Environment.DIRECTORY_DOWNLOADS + "/Optimizer-OGG-Compressed/" + relativePath.trim('/') + "/"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "EMPTY_FOLDER.txt")
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("No se pudo crear la carpeta vacía: $relativePath")
        try {
            contentResolver.openOutputStream(uri, "w")?.bufferedWriter()?.use {
                it.write("Esta carpeta estaba vacía o no contenía audios compatibles al procesar.")
            } ?: error("No se pudo escribir el marcador de carpeta")
            val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            contentResolver.update(uri, ready, null, null)
        } catch (e: Exception) {
            contentResolver.delete(uri, null, null)
            throw e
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
        updateChecksActive = false
        updateHandler.removeCallbacks(updateCheckTask)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        executor.shutdown()
        fileWorkers.shutdown()
        updateExecutor.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_FOLDER = 4103
        private const val PREFS = "optimizer_ogg"
        private const val KEY_FOLDERS = "selected_folders"
        private const val KEY_NOTIFIED_COMMIT = "last_notified_commit"
        private const val REQUEST_NOTIFICATIONS = 4104
        private const val UPDATE_CHANNEL_ID = "optimizer_ogg_updates"
        private const val UPDATE_NOTIFICATION_ID = 5101
        private const val UPDATE_CHECK_INTERVAL_MS = 30L * 60L * 1000L
        private const val UPDATE_API_URL = "https://api.github.com/repos/unknown1232199/Optimizer-OGG/commits?sha=test%2Foptivorbis-multifolder&per_page=1"
        private const val UPDATE_COMMITS_URL = "https://github.com/unknown1232199/Optimizer-OGG/commits/test/optivorbis-multifolder"
        private val AUDIO_EXTENSIONS = setOf("ogg", "oga", "opus")
    }
}
