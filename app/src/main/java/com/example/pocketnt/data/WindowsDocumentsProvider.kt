package com.example.pocketnt.data

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import com.example.pocketnt.R
import java.io.File
import java.io.FileNotFoundException

class WindowsDocumentsProvider : DocumentsProvider() {
    private val defaultRootProjection = arrayOf(
        DocumentsContract.Root.COLUMN_ROOT_ID,
        DocumentsContract.Root.COLUMN_FLAGS,
        DocumentsContract.Root.COLUMN_ICON,
        DocumentsContract.Root.COLUMN_TITLE,
        DocumentsContract.Root.COLUMN_DOCUMENT_ID
    )

    private val defaultDocProjection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        DocumentsContract.Document.COLUMN_FLAGS,
        DocumentsContract.Document.COLUMN_SIZE
    )

    private fun rootFile(): File = File(context!!.filesDir, "rootfs")

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val cursor = MatrixCursor(projection ?: defaultRootProjection)
        val root = rootFile()
        if (!root.isDirectory) return cursor
        cursor.newRow().apply {
            add(DocumentsContract.Root.COLUMN_ROOT_ID, "pocketnt_c")
            add(DocumentsContract.Root.COLUMN_FLAGS, DocumentsContract.Root.FLAG_LOCAL_ONLY)
            add(DocumentsContract.Root.COLUMN_ICON, R.mipmap.ic_launcher)
            add(DocumentsContract.Root.COLUMN_TITLE, context?.getString(R.string.app_name) ?: "PocketNT")
            add(DocumentsContract.Root.COLUMN_DOCUMENT_ID, "")
        }
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val cursor = MatrixCursor(projection ?: defaultDocProjection)
        includeFile(cursor, resolveSafe(documentId), documentId)
        return cursor
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val cursor = MatrixCursor(projection ?: defaultDocProjection)
        val parent = resolveSafe(parentDocumentId)
        parent.listFiles()?.forEach { child ->
            val rel = if (parentDocumentId.isEmpty()) child.name else "$parentDocumentId/${child.name}"
            includeFile(cursor, child, rel)
        }
        return cursor
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val file = resolveSafe(documentId)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
    }

    private fun resolveSafe(relPath: String): File {
        val root = rootFile().canonicalFile
        val target = if (relPath.isEmpty()) root else File(root, relPath).canonicalFile
        if (target != root && !target.path.startsWith(root.path + File.separator)) {
            throw FileNotFoundException("Invalid path")
        }
        return target
    }

    private fun includeFile(cursor: MatrixCursor, file: File, id: String) {
        val mime = if (file.isDirectory) {
            DocumentsContract.Document.MIME_TYPE_DIR
        } else {
            MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(file.extension.lowercase())
                ?: "application/octet-stream"
        }
        cursor.newRow().apply {
            add(DocumentsContract.Document.COLUMN_DOCUMENT_ID, id)
            add(DocumentsContract.Document.COLUMN_MIME_TYPE, mime)
            add(DocumentsContract.Document.COLUMN_DISPLAY_NAME, if (id.isEmpty()) "C:" else file.name)
            add(DocumentsContract.Document.COLUMN_LAST_MODIFIED, file.lastModified())
            add(DocumentsContract.Document.COLUMN_FLAGS, 0)
            add(DocumentsContract.Document.COLUMN_SIZE, file.length())
        }
    }
}
