package com.simgamelabs.pocketnode

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream

data class FileMetadata(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    val modified: Long,
    val directory: Boolean
)

class FolderGateway(private val context: Context, private val tree: Uri) {
    private val resolver = context.contentResolver
    private val rootId = DocumentsContract.getTreeDocumentId(tree)
    private fun doc(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)
    private fun children(id: String) = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)

    fun list(parent: String = rootId): JSONArray {
        checkId(parent)
        val out = JSONArray()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        resolver.query(children(parent), projection, null, null, DocumentsContract.Document.COLUMN_DISPLAY_NAME + " ASC")?.use { c ->
            while (c.moveToNext()) {
                val mime = c.getString(2) ?: "application/octet-stream"
                out.put(JSONObject()
                    .put("id", c.getString(0))
                    .put("name", c.getString(1) ?: "Unnamed")
                    .put("mimeType", mime)
                    .put("directory", mime == DocumentsContract.Document.MIME_TYPE_DIR)
                    .put("size", if (c.isNull(3)) 0 else c.getLong(3))
                    .put("modified", if (c.isNull(4)) 0 else c.getLong(4)))
            }
        } ?: error("Storage provider could not list this folder")
        return out
    }

    fun metadata(id: String): FileMetadata? {
        checkId(id)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        return resolver.query(doc(id), projection, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            val mime = c.getString(2) ?: "application/octet-stream"
            FileMetadata(
                id = c.getString(0) ?: id,
                name = c.getString(1) ?: "download",
                mimeType = mime,
                size = if (c.isNull(3)) -1L else c.getLong(3),
                modified = if (c.isNull(4)) 0L else c.getLong(4),
                directory = mime == DocumentsContract.Document.MIME_TYPE_DIR
            )
        }
    }

    fun rootId() = rootId
    fun open(id: String): InputStream { checkId(id); return resolver.openInputStream(doc(id)) ?: error("Cannot read file") }
    fun openDescriptor(id: String): ParcelFileDescriptor? {
        checkId(id)
        return try { resolver.openFileDescriptor(doc(id), "r") } catch (_: Exception) { null }
    }

    fun createFolder(parent: String, name: String): String {
        checkId(parent); safeName(name)
        return DocumentsContract.createDocument(resolver, doc(parent), DocumentsContract.Document.MIME_TYPE_DIR, name)
            ?.let { DocumentsContract.getDocumentId(it) } ?: error("Create folder failed")
    }

    fun createFile(parent: String, name: String, mime: String): Pair<String, OutputStream> {
        checkId(parent); safeName(name)
        val uri = DocumentsContract.createDocument(resolver, doc(parent), mime, name) ?: error("Create file failed")
        return DocumentsContract.getDocumentId(uri) to (resolver.openOutputStream(uri, "w") ?: error("Cannot write file"))
    }

    fun rename(id: String, name: String): String {
        checkId(id); require(id != rootId) { "Cannot rename selected root folder" }; safeName(name)
        return DocumentsContract.renameDocument(resolver, doc(id), name)?.let { DocumentsContract.getDocumentId(it) } ?: error("Rename failed")
    }

    fun delete(id: String) {
        checkId(id); require(id != rootId) { "Cannot delete selected root folder" }
        check(DocumentsContract.deleteDocument(resolver, doc(id))) { "Delete failed" }
    }

    fun move(id: String, destination: String, sourceParent: String? = null): String {
        checkId(id); checkId(destination)
        require(id != rootId) { "Cannot move selected root folder" }
        val parent = sourceParent?.takeIf { it.isNotBlank() }?.also { checkId(it) }
            ?: id.substringBeforeLast('/', rootId)
        checkId(parent)
        require(parent != destination) { "Item is already in that folder" }
        require(id != destination && !destination.startsWith(id.trimEnd('/') + "/")) {
            "Cannot move a folder into itself"
        }
        return DocumentsContract.moveDocument(resolver, doc(id), doc(parent), doc(destination))
            ?.let { DocumentsContract.getDocumentId(it) } ?: error("This storage provider does not support moving files")
    }

    fun verifyId(id: String) = checkId(id)

    private fun checkId(id: String) {
        require(id.isNotBlank() && id.length <= 2048 && id.none { it.code < 32 }) { "Invalid document id" }
        // SAF document IDs are opaque. Accept only the selected root or descendants of its ID.
        require(id == rootId || id.startsWith(rootId.trimEnd('/') + "/")) { "Item is outside the selected folder" }
        require(id.removePrefix(rootId).split('/').none { it == ".." || it == "." }) { "Invalid document id" }
    }

    private fun safeName(name: String) {
        require(HttpSecurity.isSafeFilename(name)) { "Invalid file name" }
    }
}
