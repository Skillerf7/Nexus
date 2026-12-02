package com.nexus.localai.model

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.InputStream

/**
 * Modellordner über das Storage Access Framework (ACTION_OPEN_DOCUMENT_TREE). Kein pauschaler Speicherzugriff,
 * kein fester Pfad wie /storage/emulated/0/KI. Abfragen laufen direkt über den ContentResolver (schnell, ohne DocumentFile-Overhead).
 */
class SafModelSource(context: Context, private val treeUri: Uri) : ModelSource {

    private val resolver: ContentResolver = context.applicationContext.contentResolver

    override fun list(dirId: String?): List<ModelSource.Entry> {
        val parentDocId = if (dirId == null) {
            DocumentsContract.getTreeDocumentId(treeUri)
        } else {
            DocumentsContract.getDocumentId(Uri.parse(dirId))
        }
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val out = ArrayList<ModelSource.Entry>()
        resolver.query(children, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val docId = c.getString(0)
                val mime = c.getString(4).orEmpty()
                out.add(
                    ModelSource.Entry(
                        id = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString(),
                        name = c.getString(1).orEmpty(),
                        size = if (c.isNull(2)) 0L else c.getLong(2),
                        lastModified = if (c.isNull(3)) 0L else c.getLong(3),
                        isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    )
                )
            }
        }
        return out
    }

    override fun open(id: String): InputStream? = resolver.openInputStream(Uri.parse(id))

    companion object {
        /**
         * Liefert eine Quelle nur, wenn die Leseberechtigung für die Baum-URI noch persistiert ist.
         * null → Berechtigung fehlt/widerrufen (z. B. nach Neuinstallation oder Entzug in den Systemeinstellungen).
         */
        fun create(context: Context, treeUriString: String): SafModelSource? {
            val uri = Uri.parse(treeUriString)
            val granted = context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
            return if (granted) SafModelSource(context, uri) else null
        }
    }
}
