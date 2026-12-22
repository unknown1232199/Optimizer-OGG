package com.unknown.optimizerogg

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var progress: ProgressBar
    private lateinit var runButton: Button
    private lateinit var folderLabel: TextView
    private lateinit var qualityLabel: TextView
    private var selectedTree: Uri? = null
    private var files: List<Uri> = emptyList()
    private var quality = 5

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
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
    private fun label(value: String) = text(value, 10f, 0xFF73D5B2.toInt(), true).apply {
        letterSpacing = .12f
    }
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
        content.addView(text("Comprimí cientos de audios de una carpeta en un solo proceso.", 14f, 0xFF9EABC0.toInt()).apply {
            setPadding(0, 0, 0, dp(22))
        })

        val folder = card()
        folder.addView(label("01  /  CARPETA"))
        folderLabel = text("Todavía no seleccionaste una carpeta", 14f, 0xFFDCE5F4.toInt()).apply {
            setPadding(0, dp(12), 0, dp(12))
        }
        folder.addView(folderLabel)
        folder.addView(button("Elegir carpeta", 0xFF293B55.toInt()).apply {
            setOnClickListener { openFolderPicker() }
        })
        content.addView(folder)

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
        settings.addView(text("Q5 recomendado. La recompresión reduce el tamaño, pero no es matemáticamente sin pérdida.", 12f, 0xFF9EABC0.toInt()).apply {
            setPadding(0, dp(8), 0, 0)
        })
        content.addView(settings)

        val result = card()
        result.addView(label("03  /  PROGRESO"))
        status = text("Esperando una carpeta", 16f, Color.WHITE, true).apply {
            setPadding(0, dp(12), 0, dp(4))
        }
        details = text("Los originales no se modifican. El resultado se guarda en otra carpeta.", 13f, 0xFF9EABC0.toInt())
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; visibility = View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF73D5B2.toInt())
        }
        result.addView(status); result.addView(details); result.addView(progress)
        content.addView(result)

        runButton = button("COMPRIMIR CARPETA", 0xFF73D5B2.toInt(), 0xFF07130F.toInt()).apply {
            isEnabled = false
            setOnClickListener { compressAll() }
        }
        content.addView(runButton)
        content.addView(text("PROCESAMIENTO LOCAL · TUS ARCHIVOS NO SE SUBEN", 10f, 0xFF65748A.toInt()).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(20), 0, 0)
        })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }

    private fun openFolderPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        )
        startActivityForResult(intent, PICK_FOLDER)
    }

    @Deprecated("Legacy result API retained for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_FOLDER || resultCode != RESULT_OK) return
        val tree = data?.data ?: return
        contentResolver.takePersistableUriPermission(tree,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        selectedTree = tree
        status.text = "Analizando carpeta…"
        runButton.isEnabled = false
        executor.execute {
            val found = findOggFiles(tree)
            handler.post {
                files = found
                folderLabel.text = DocumentsContract.getTreeDocumentId(tree)
                status.text = if (found.isEmpty()) "No se encontraron audios OGG" else "Carpeta lista"
                details.text = "${found.size} archivos encontrados, incluidas subcarpetas."
                runButton.isEnabled = found.isNotEmpty()
            }
        }
    }

    private fun findOggFiles(tree: Uri): List<Uri> {
        val result = ArrayList<Uri>()
        walk(tree, DocumentsContract.getTreeDocumentId(tree), result)
        return result
    }

    private fun walk(tree: Uri, parentId: String, output: MutableList<Uri>) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
        contentResolver.query(children, cols, null, null, null)?.use { c ->
            val id = c.getColumnIndexOrThrow(cols[0])
            val name = c.getColumnIndexOrThrow(cols[1])
            val type = c.getColumnIndexOrThrow(cols[2])
            while (c.moveToNext()) {
                val docId = c.getString(id)
                val fileName = c.getString(name)
                if (c.getString(type) == DocumentsContract.Document.MIME_TYPE_DIR) walk(tree, docId, output)
                else if (fileName.endsWith(".ogg", true) || fileName.endsWith(".oga", true) || fileName.endsWith(".opus", true))
                    output.add(DocumentsContract.buildDocumentUriUsingTree(tree, docId))
            }
        }
    }

    private fun compressAll() {
        val tree = selectedTree ?: return
        runButton.isEnabled = false
        progress.visibility = View.VISIBLE
        progress.progress = 0
        executor.execute {
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val root = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
            val outRoot = createOrFindDirectory(root, "Optimizer-OGG-Compressed")
            var reduced = 0; var unchanged = 0; var errors = 0
            var totalBefore = 0L; var totalAfter = 0L
            files.forEachIndexed { index, source ->
                try {
                    val name = queryName(source) ?: "audio_${index}.ogg"
                    val parent = ensureDirectoryPath(outRoot, relativeParentPath(tree, source))
                    val inputFile = File.createTempFile("ogg_source_", ".tmp", cacheDir)
                    val outputFile = File.createTempFile("ogg_encoded_", ".ogg", cacheDir)
                    try {
                        contentResolver.openInputStream(source)?.use { input ->
                            inputFile.outputStream().buffered().use { output -> input.copyTo(output, 64 * 1024) }
                        } ?: error("No se pudo leer")
                        val oldSize = inputFile.length()
                        if (!OggCompressor.compress(inputFile, outputFile, quality)) error("Falló la codificación")
                        val useEncoded = outputFile.length() in 1 until oldSize
                        val chosen = if (useEncoded) outputFile else inputFile
                        if (useEncoded) reduced++ else unchanged++
                        totalBefore += oldSize
                        totalAfter += chosen.length()
                        val target = createOrReplaceFile(parent, name)
                        contentResolver.openOutputStream(target, "wt")?.use { output ->
                            chosen.inputStream().buffered().use { input -> input.copyTo(output, 64 * 1024) }
                        } ?: error("No se pudo guardar")
                    } finally {
                        inputFile.delete(); outputFile.delete()
                    }
                } catch (_: Exception) { errors++ }
                val done = index + 1
                handler.post {
                    progress.progress = done * 100 / files.size.coerceAtLeast(1)
                    status.text = "Comprimiendo $done / ${files.size}"
                }
            }
            val saved = (totalBefore - totalAfter).coerceAtLeast(0L)
            handler.post {
                status.text = "Proceso terminado"
                details.text = "Reducidos: $reduced\nSin reducción: $unchanged\nErrores: $errors\nOriginal: ${formatBytes(totalBefore)}\nSalida: ${formatBytes(totalAfter)}\nAhorrado: ${formatBytes(saved)}\n\nOptimizer-OGG-Compressed"
                progress.visibility = View.GONE
                runButton.isEnabled = files.isNotEmpty()
                AlertDialog.Builder(this).setTitle("Compresión finalizada")
                    .setMessage("Archivos reducidos: $reduced\nEspacio ahorrado: ${formatBytes(saved)}\nLos archivos originales siguen intactos.")
                    .setPositiveButton("Aceptar", null).show()
            }
        }
    }

    private fun queryName(uri: Uri): String? = contentResolver.query(uri,
        arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }

    private fun createOrFindDirectory(parent: Uri, name: String): Uri =
        findChild(parent, name) ?: DocumentsContract.createDocument(contentResolver, parent,
            DocumentsContract.Document.MIME_TYPE_DIR, name) ?: error("No se pudo crear carpeta")

    private fun ensureDirectoryPath(root: Uri, path: String): Uri {
        var current = root
        path.split('/').filter { it.isNotBlank() }.forEach { current = createOrFindDirectory(current, it) }
        return current
    }

    private fun findChild(parent: Uri, name: String): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(parent, DocumentsContract.getDocumentId(parent))
        return contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            val id = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val n = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (c.moveToNext()) if (c.getString(n) == name)
                return@use DocumentsContract.buildDocumentUriUsingTree(parent, c.getString(id))
            null
        }
    }

    private fun createOrReplaceFile(parent: Uri, name: String): Uri {
        findChild(parent, name)?.let { DocumentsContract.deleteDocument(contentResolver, it) }
        return DocumentsContract.createDocument(contentResolver, parent, "audio/ogg", name)
            ?: error("No se pudo crear archivo")
    }

    private fun relativeParentPath(tree: Uri, file: Uri): String {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val parentId = DocumentsContract.getDocumentId(file).substringBeforeLast('/', "")
        if (parentId.isBlank() || parentId == rootId) return ""
        return parentId.removePrefix(rootId).trimStart('/')
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "${bytes} B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
    }

    override fun onDestroy() { executor.shutdown(); super.onDestroy() }
    companion object { private const val PICK_FOLDER = 4102 }
}
