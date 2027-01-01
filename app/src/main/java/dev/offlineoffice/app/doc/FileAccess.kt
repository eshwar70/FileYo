// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the provider tells us about a document. */
data class DocumentMeta(val displayName: String, val mimeType: String?, val size: Long?, val lastModified: Long?)

/** Thrown when the destination changed on disk since we opened it. */
class ExternalChangeException : IOException("The file was changed by another app since it was opened")

/**
 * All file I/O goes through the Storage Access Framework; the app holds no storage permission.
 * Private copies live in app storage under files/working/<tabId>/.
 */
class FileAccess(private val context: Context) {
    private val resolver: ContentResolver get() = context.contentResolver

    suspend fun meta(uri: Uri, mimeHint: String? = null): DocumentMeta = withContext(Dispatchers.IO) {
        var name: String? = null
        var size: Long? = null
        // A share provider may expose a stream but omit SIZE, reorder columns or
        // implement no metadata query at all. Reading still requires its URI grant.
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIndex = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0) name = c.getString(nameIndex)
                    if (sizeIndex >= 0 && !c.isNull(sizeIndex)) size = c.getLong(sizeIndex).takeIf { it >= 0 }
                }
            }
        }
        val rawName = name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        val provider = runCatching { resolver.getType(uri) }.getOrNull()
        val suffix = rawName.substringAfterLast('.', "").lowercase()
        val label = provider?.substringBefore(';')?.lowercase()
        val inferred = when {
            DocumentKind.detect(rawName,null) != null || suffix in Attachment.images || suffix in Attachment.previews -> null
            label in Attachment.types && label != "application/zip" -> Attachment.types[label]
            label?.startsWith("image/") == true || DocumentKind.detect(null,label) != null -> null
            else -> runCatching { resolver.openInputStream(uri)?.use { Attachment.probe(it) } }.getOrNull()
                ?: Attachment.types[label]
        }
        val (displayName, type) = DocumentKind.resolve(
            if (inferred == null) rawName else "$rawName.$inferred", provider,
            mimeHint,
        )
        DocumentMeta(displayName, type, size, lastModified(uri))
    }

    /** Never call ContentResolver.delete on arbitrary provider or collection URIs. */
    internal suspend fun deletionTarget(uri: Uri): DeleteTarget? = withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return@withContext null
        val document = DocumentsContract.isDocumentUri(context, uri)
        val columns = if (document) {
            if (resolver.persistedUriPermissions.none { it.uri == uri && it.isWritePermission }) return@withContext null
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_FLAGS)
        } else {
            val id = uri.lastPathSegment?.toLongOrNull() ?: return@withContext null
            val downloads = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val primary = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            if (id <= 0 || listOf(downloads, primary).none { android.content.ContentUris.withAppendedId(it, id) == uri })
                return@withContext null
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.OWNER_PACKAGE_NAME)
        }
        resolver.query(uri, columns, null, null, null)?.use { cursor ->
            if (cursor.count != 1 || !cursor.moveToFirst()) return@use null
            val allowed = if (document) {
                cursor.getInt(3) and DocumentsContract.Document.FLAG_SUPPORTS_DELETE != 0
            } else cursor.getString(3) == context.packageName
            if (!allowed || cursor.isNull(0)) return@use null
            DeleteTarget(uri, cursor.getString(0), if (cursor.isNull(1)) null else cursor.getLong(1),
                if (cursor.isNull(2)) null else cursor.getLong(2), document)
        }
    }

    internal suspend fun deleteConfirmed(target: DeleteTarget): Boolean = withContext(Dispatchers.IO) {
        if (deletionTarget(target.uri) != target) return@withContext false
        if (target.document) DocumentsContract.deleteDocument(resolver, target.uri)
        else resolver.delete(target.uri, null, null) == 1
    }

    /** Takes a persistable grant if the provider offers one. Returns true on success. */
    fun tryPersist(uri: Uri, writable: Boolean): Boolean {
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        val flags = if (writable) read or Intent.FLAG_GRANT_WRITE_URI_PERMISSION else read
        return runCatching { resolver.takePersistableUriPermission(uri, flags) }.isSuccess ||
            (writable && runCatching { resolver.takePersistableUriPermission(uri, read) }.isSuccess)
    }

    fun release(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.releasePersistableUriPermission(uri, flags) }
    }

    fun hasPersistedGrant(uri: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }

    private fun safeTabDir(tabId: String): File {
        require(tabId.isNotBlank() && File(tabId).name == tabId && tabId != "." && tabId != ".." && '\\' !in tabId && '\u0000' !in tabId) {
            "Invalid tab id"
        }
        return File(context.filesDir, "working/$tabId")
    }

    fun workingDir(tabId: String): File = safeTabDir(tabId).apply { mkdirs() }

    /** Copies the document into private storage so it outlives a temporary grant. */
    suspend fun copyToPrivate(uri: Uri, tabId: String, displayName: String): File = withContext(Dispatchers.IO) {
        val dir = workingDir(tabId)
        val target = File(dir, DocumentKind.safeName(displayName))
        // A temporary share grant can fail on refresh. Keep the original copy intact.
        val staged = File.createTempFile("incoming-", ".tmp", dir)
        try {
            val stream = resolver.openInputStream(uri) ?: throw IOException("Cannot read $displayName")
            stream.use { input -> FileOutputStream(staged).use { input.copyTo(it) } }
            checkAttachment(staged,displayName)
            if (!staged.renameTo(target)) throw IOException("Cannot store $displayName")
            target
        } finally {
            staged.delete()
        }
    }

    fun deleteWorkingDir(tabId: String) {
        safeTabDir(tabId).deleteRecursively()
    }

    /**
     * Writes the staged [source] to [uri] and verifies the content on readback.
     * Providers do not necessarily support atomic replacement.
     *
     * If [expectedSize]/[expectedModified] are given and the destination no longer matches,
     * throws [ExternalChangeException] so the UI can offer Overwrite / Save as copy.
     */
    suspend fun safeWrite(uri: Uri, source: File, expectedSize: Long? = null, expectedModified: Long? = null) =
        withContext(Dispatchers.IO) {
            if (expectedSize != null || expectedModified != null) {
                val now = meta(uri)
                val sizeChanged = expectedSize != null && now.size != null && now.size != expectedSize
                val timeChanged = expectedModified != null && now.lastModified != null && now.lastModified != expectedModified
                if (sizeChanged || timeChanged) throw ExternalChangeException()
            }
            verifiedWrite(source, { resolver.openOutputStream(uri, "wt") }, { resolver.openInputStream(uri) })
        }

    private fun lastModified(uri: Uri): Long? {
        if (!DocumentsContract.isDocumentUri(context, uri)) return null
        return runCatching {
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
            }
        }.getOrNull()
    }
}


internal data class DeleteTarget(
    val uri: Uri, val name: String, val size: Long?, val modified: Long?, val document: Boolean,
)
