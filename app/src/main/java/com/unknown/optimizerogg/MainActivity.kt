package com.unknown.optimizerogg

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.database.Cursor
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var progress: ProgressBar
    private lateinit var optimizeButton: Button
    private var selectedTree: Uri? = null
    private var files: List<Uri> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFF11151D.toInt())
        }
        val title = TextView(this).apply {
            text = "Optimizer OGG"
            textSize = 26f
            setTextColor(0xFFFFFFFF.toInt())
        }
        val subtitle = TextView(this).apply {
            text = "Optimización segura sin recodificar audio"
            textSize = 14f
            setTextColor(0xFFB8C1D1.toInt())
            setPadding(0, 8, 0, 22)
        }
        val choose = Button(this).apply {
            text = "Seleccionar carpeta"
            setOnClickListener { openFolderPicker() }
        }
        status = TextView(this).apply {
            text = "Seleccioná una carpeta que contenga archivos OGG."
            textSize = 16f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 20, 0, 12)
        }
        details = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFFB8C1D1.toInt())
            setPadding(0, 8, 0, 18)
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
            max = 100
        }
        optimizeButton = Button(this).apply {
            text = "Optimizar carpeta"
            isEnabled = false
            setOnClickListener { optimizeAll() }
        }
        val note = TextView(this).apply {
            text = "Modo sin pérdida: no cambia el audio ni vuelve a codificarlo. Solo elimina datos sobrantes posteriores al último paquete OGG válido. Si un archivo ya está limpio, se copia intacto."
            textSize = 12f
            setTextColor(0xFF8793A6.toInt())
            setPadding(0, 24, 0, 0)
        }
        root.addView(title)
        root.addView(subtitle)
        root.addView(choose)
        root.addView(status)
        root.addView(details)
        root.addView(progress)
        root.addView(optimizeButton)
        root.addView(note)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun openFolderPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        )
        startActivityForResult(intent, PICK_FOLDER)
    }

    @Deprecated("Legacy result API retained for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_FOLDER || resultCode != Activity.RESULT_OK) return
        val tree = data?.data ?: return
        contentResolver.takePersistableUriPermission(
            tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        selectedTree = tree
        status.text = "Analizando carpeta…"
        optimizeButton.isEnabled = false
        executor.execute {
            val found = findOggFiles(tree)
            handler.post {
                files = found
                status.text = if (found.isEmpty()) "No se encontraron archivos .ogg." else "Carpeta lista."
                details.text = "${found.size} archivos OGG encontrados (incluye subcarpetas)."
                optimizeButton.isEnabled = found.isNotEmpty()
            }
        }
    }

    private fun findOggFiles(tree: Uri): List<Uri> {
        val result = ArrayList<Uri>()
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        walk(tree, rootId, result)
        return result
    }

    private fun walk(tree: Uri, parentId: String, output: MutableList<Uri>) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        contentResolver.query(children, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val typeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val id = cursor.getString(idCol)
                val name = cursor.getString(nameCol)
                if (cursor.getString(typeCol) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    walk(tree, id, output)
                } else if (name.endsWith(".ogg", true)) {
                    output.add(DocumentsContract.buildDocumentUriUsingTree(tree, id))
                }
            }
        }
    }

    private fun optimizeAll() {
        val tree = selectedTree ?: return
        optimizeButton.isEnabled = false
        progress.visibility = View.VISIBLE
        progress.progress = 0
        status.text = "Optimizando…"
        executor.execute {
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val rootDoc = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
            val outputDir = createOrFindDirectory(rootDoc, "Optimizer-OGG-Optimized")
            var processed = 0
            var saved = 0L
            var errors = 0
            files.forEach { source ->
                try {
                    val name = queryName(source) ?: "audio_$processed.ogg"
                    val relative = relativeParentPath(tree, source)
                    val destinationParent = ensureDirectoryPath(outputDir, relative)
                    val target = createOrReplaceFile(destinationParent, name)
                    val input = contentResolver.openInputStream(source)
                    val output = contentResolver.openOutputStream(target, "wt")
                    if (input == null || output == null) throw IllegalStateException("No se pudo abrir el archivo")
                    input.use { ins -> output.use { outs ->
                        val result = OggSafeOptimizer.copyAndTrim(ins, outs, cacheDir)
                        saved += result.bytesRemoved
                    } }
                } catch (_: Exception) { errors++ }
                processed++
                val pct = processed * 100 / files.size.coerceAtLeast(1)
                handler.post { progress.progress = pct }
            }
            handler.post {
                status.text = "Proceso terminado"
                details.text = "Procesados: $processed\nDatos sobrantes eliminados: ${formatBytes(saved)}\nErrores: $errors\n\nSalida: Optimizer-OGG-Optimized"
                optimizeButton.isEnabled = true
                progress.visibility = View.GONE
                AlertDialog.Builder(this)
                    .setTitle("Optimización finalizada")
                    .setMessage("Se procesaron $processed archivos. Se eliminaron ${formatBytes(saved)} de datos sobrantes.")
                    .setPositiveButton("Aceptar", null).show()
            }
        }
    }

    private fun queryName(uri: Uri): String? = contentResolver.query(
        uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null
    )?.use { if (it.moveToFirst()) it.getString(0) else null }

    private fun createOrFindDirectory(parent: Uri, name: String): Uri {
        val existing = findChild(parent, name)
        return existing ?: DocumentsContract.createDocument(contentResolver, parent,
            DocumentsContract.Document.MIME_TYPE_DIR, name) ?: error("No se pudo crear carpeta")
    }

    private fun ensureDirectoryPath(root: Uri, path: String): Uri {
        var current = root
        if (path.isBlank()) return current
        path.split('/').filter { it.isNotBlank() }.forEach { current = createOrFindDirectory(current, it) }
        return current
    }

    private fun findChild(parent: Uri, name: String): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(parent, DocumentsContract.getDocumentId(parent))
        return contentResolver.query(children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (c.moveToNext()) if (c.getString(nameCol) == name)
                return@use DocumentsContract.buildDocumentUriUsingTree(parent, c.getString(idCol))
            null
        }
    }

    private fun createOrReplaceFile(parent: Uri, name: String): Uri {
        findChild(parent, name)?.let { DocumentsContract.deleteDocument(contentResolver, it) }
        return DocumentsContract.createDocument(contentResolver, parent, "audio/ogg", name)
            ?: error("No se pudo crear archivo de salida")
    }

    private fun relativeParentPath(tree: Uri, file: Uri): String {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val fileId = DocumentsContract.getDocumentId(file)
        val parentId = fileId.substringBeforeLast('/', "")
        if (parentId.isBlank() || parentId == rootId) return ""
        val rootParts = rootId.split('/')
        val parentParts = parentId.split('/')
        return parentParts.drop(rootParts.size).joinToString("/")
    }

    private fun formatBytes(value: Long): String = when {
        value < 1024 -> "$value B"
        value < 1024 * 1024 -> "%.2f KB".format(value / 1024.0)
        else -> "%.2f MB".format(value / (1024.0 * 1024.0))
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }

    companion object { private const val PICK_FOLDER = 4102 }
}
