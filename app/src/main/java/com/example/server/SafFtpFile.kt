package com.example.server

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import org.apache.ftpserver.ftplet.FtpFile
import org.apache.ftpserver.ftplet.User
import org.apache.ftpserver.usermanager.impl.WriteRequest
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

object SafVolumeResolver {

    private val DOC_PROJECTION = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        DocumentsContract.Document.COLUMN_FLAGS
    )

    fun resolve(
        context: Context,
        treeUri: Uri,
        ftpVolumeName: String,
        subPath: String,
        user: User
    ): FtpFile {
        val treeDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            return NonExistentFtpFile("/$ftpVolumeName/$subPath".trimEnd('/'), user)
        }

        val volumeRootPath = "/$ftpVolumeName"
        if (subPath.isEmpty()) {
            return SafFtpFile(
                context = context,
                treeUri = treeUri,
                ftpPath = volumeRootPath,
                docId = treeDocId,
                parentDocId = null,
                isVolumeRoot = true,
                exists = true,
                isDir = true,
                fileSize = 0L,
                lastModifiedTime = 0L,
                docFlags = DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE,
                parentFlags = 0,
                user = user
            )
        }

        val segments = subPath.split('/').filter { it.isNotEmpty() }
        var currentDocId = treeDocId
        var currentFlags = DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE

        for (index in segments.indices) {
            val segment = segments[index]
            val isLast = index == segments.lastIndex
            val childMatch = findChildByName(context, treeUri, currentDocId, segment)

            if (childMatch == null) {
                return if (isLast) {
                    SafFtpFile(
                        context = context,
                        treeUri = treeUri,
                        ftpPath = "$volumeRootPath/${segments.joinToString("/")}",
                        docId = "",
                        parentDocId = currentDocId,
                        isVolumeRoot = false,
                        exists = false,
                        isDir = false,
                        fileSize = 0L,
                        lastModifiedTime = 0L,
                        docFlags = 0,
                        parentFlags = currentFlags,
                        user = user
                    )
                } else {
                    NonExistentFtpFile("$volumeRootPath/$subPath", user)
                }
            }

            if (isLast) {
                return SafFtpFile(
                    context = context,
                    treeUri = treeUri,
                    ftpPath = "$volumeRootPath/${segments.joinToString("/")}",
                    docId = childMatch.docId,
                    parentDocId = currentDocId,
                    isVolumeRoot = false,
                    exists = true,
                    isDir = childMatch.isDirectory,
                    fileSize = childMatch.size,
                    lastModifiedTime = childMatch.lastModified,
                    docFlags = childMatch.flags,
                    parentFlags = currentFlags,
                    user = user
                )
            }

            if (!childMatch.isDirectory) {
                return NonExistentFtpFile("$volumeRootPath/$subPath", user)
            }
            currentDocId = childMatch.docId
            currentFlags = childMatch.flags
        }

        return NonExistentFtpFile("$volumeRootPath/$subPath", user)
    }

    private data class ChildDocMetadata(
        val docId: String,
        val name: String,
        val isDirectory: Boolean,
        val size: Long,
        val lastModified: Long,
        val flags: Int
    )

    private fun findChildByName(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        targetName: String
    ): ChildDocMetadata? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        var caseInsensitiveFallback: ChildDocMetadata? = null

        try {
            context.contentResolver.query(childrenUri, DOC_PROJECTION, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: ""
                    val size = if (cursor.isNull(3)) 0L else cursor.getLong(3)
                    val modified = if (cursor.isNull(4)) 0L else cursor.getLong(4)
                    val flags = if (cursor.isNull(5)) 0 else cursor.getInt(5)
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR

                    val meta = ChildDocMetadata(docId, name, isDir, size, modified, flags)
                    if (name == targetName) {
                        return meta
                    }
                    if (caseInsensitiveFallback == null && name.equals(targetName, ignoreCase = true)) {
                        caseInsensitiveFallback = meta
                    }
                }
            }
        } catch (_: Exception) {
        }

        return caseInsensitiveFallback
    }

    internal fun listChildren(
        context: Context,
        treeUri: Uri,
        parentFtpPath: String,
        parentDocId: String,
        parentFlags: Int,
        user: User
    ): List<FtpFile> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val items = mutableListOf<ChildDocMetadata>()

        try {
            context.contentResolver.query(childrenUri, DOC_PROJECTION, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: ""
                    val size = if (cursor.isNull(3)) 0L else cursor.getLong(3)
                    val modified = if (cursor.isNull(4)) 0L else cursor.getLong(4)
                    val flags = if (cursor.isNull(5)) 0 else cursor.getInt(5)
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    items.add(ChildDocMetadata(docId, name, isDir, size, modified, flags))
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }

        return items
            .sortedWith(compareBy<ChildDocMetadata> { !it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            .map { child ->
                SafFtpFile(
                    context = context,
                    treeUri = treeUri,
                    ftpPath = "$parentFtpPath/${child.name}",
                    docId = child.docId,
                    parentDocId = parentDocId,
                    isVolumeRoot = false,
                    exists = true,
                    isDir = child.isDirectory,
                    fileSize = if (child.isDirectory) 0L else child.size,
                    lastModifiedTime = child.lastModified,
                    docFlags = child.flags,
                    parentFlags = parentFlags,
                    user = user
                )
            }
    }
}

class SafFtpFile(
    private val context: Context,
    val treeUri: Uri,
    private val ftpPath: String,
    var docId: String,
    val parentDocId: String?,
    val isVolumeRoot: Boolean,
    private var exists: Boolean,
    private var isDir: Boolean,
    private val fileSize: Long,
    private val lastModifiedTime: Long,
    private val docFlags: Int,
    private val parentFlags: Int,
    private val user: User
) : FtpFile {

    override fun getAbsolutePath(): String = ftpPath

    override fun getName(): String {
        if (ftpPath == "/") return "/"
        return ftpPath.substringAfterLast('/')
    }

    override fun isHidden(): Boolean = !isVolumeRoot && name.startsWith(".")

    override fun isDirectory(): Boolean = exists && isDir

    override fun isFile(): Boolean = exists && !isDir

    override fun doesExist(): Boolean = exists

    override fun isReadable(): Boolean = exists

    override fun isWritable(): Boolean {
        if (user.authorize(WriteRequest(ftpPath)) == null) {
            return false
        }
        return if (exists) {
            if (isDir) {
                (docFlags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE) != 0 ||
                    (docFlags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
            } else {
                (docFlags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
            }
        } else {
            parentDocId != null && (parentFlags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE) != 0
        }
    }

    override fun isRemovable(): Boolean {
        if (isVolumeRoot || !exists) return false
        if (user.authorize(WriteRequest(ftpPath)) == null) return false
        return (docFlags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0 || isWritable()
    }

    override fun getOwnerName(): String = user.name ?: "anonymous"

    override fun getGroupName(): String = "tv"

    override fun getLinkCount(): Int = if (isDir) 3 else 1

    override fun getLastModified(): Long = lastModifiedTime

    override fun setLastModified(time: Long): Boolean = false

    override fun getSize(): Long = if (isFile) fileSize else 0L

    override fun getPhysicalFile(): Any? = null

    override fun mkdir(): Boolean {
        if (isVolumeRoot || exists || parentDocId == null) return false
        if (user.authorize(WriteRequest(ftpPath)) == null) return false
        return try {
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val created = DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name
            )
            if (created != null) {
                docId = DocumentsContract.getDocumentId(created)
                exists = true
                isDir = true
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun delete(): Boolean {
        if (isVolumeRoot || !exists || docId.isEmpty()) return false
        if (user.authorize(WriteRequest(ftpPath)) == null) return false
        return try {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val deleted = DocumentsContract.deleteDocument(context.contentResolver, docUri)
            if (deleted) {
                exists = false
            }
            deleted
        } catch (_: Exception) {
            false
        }
    }

    override fun move(destination: FtpFile): Boolean {
        if (isVolumeRoot || !exists || docId.isEmpty()) return false
        if (user.authorize(WriteRequest(ftpPath)) == null) return false
        if (destination !is SafFtpFile || destination.isVolumeRoot || destination.doesExist()) return false
        if (destination.treeUri != treeUri) return false

        val resolver = context.contentResolver
        val srcDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

        return try {
            if (parentDocId != null && parentDocId == destination.parentDocId) {
                DocumentsContract.renameDocument(resolver, srcDocUri, destination.name) != null
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                parentDocId != null &&
                destination.parentDocId != null
            ) {
                val srcParentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                val dstParentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, destination.parentDocId)
                val movedUri = DocumentsContract.moveDocument(resolver, srcDocUri, srcParentUri, dstParentUri)
                    ?: return false
                if (destination.name != name) {
                    DocumentsContract.renameDocument(resolver, movedUri, destination.name) != null
                } else {
                    true
                }
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun listFiles(): List<FtpFile>? {
        if (!isDirectory) return null
        return SafVolumeResolver.listChildren(
            context = context,
            treeUri = treeUri,
            parentFtpPath = ftpPath,
            parentDocId = docId,
            parentFlags = docFlags,
            user = user
        )
    }

    @Throws(IOException::class)
    override fun createInputStream(offset: Long): InputStream {
        if (!exists || isDir) {
            throw IOException("Cannot read file: $ftpPath")
        }
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(docUri, "r")
            ?: throw IOException("Unable to open SAF descriptor for $ftpPath")

        val fis = FileInputStream(pfd.fileDescriptor)
        try {
            if (offset > 0L) {
                try {
                    fis.channel.position(offset)
                } catch (_: IOException) {
                    skipFully(fis, offset)
                }
            }
        } catch (e: IOException) {
            runCatching { fis.close() }
            runCatching { pfd.close() }
            throw e
        }

        return object : FilterInputStream(fis) {
            override fun close() {
                try {
                    super.close()
                } finally {
                    runCatching { pfd.close() }
                }
            }
        }
    }

    @Throws(IOException::class)
    override fun createOutputStream(offset: Long): OutputStream {
        if (!isWritable) {
            throw IOException("No write permission: $ftpPath")
        }

        val resolver = context.contentResolver
        if (!exists) {
            val pId = parentDocId ?: throw IOException("Missing parent folder for $ftpPath")
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, pId)
            val createdUri = DocumentsContract.createDocument(
                resolver,
                parentUri,
                guessMimeType(name),
                name
            ) ?: throw IOException("Failed to create file on external storage: $ftpPath")
            docId = DocumentsContract.getDocumentId(createdUri)
            exists = true
            isDir = false
        }

        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val pfd: ParcelFileDescriptor = if (offset > 0L) {
            resolver.openFileDescriptor(docUri, "rw")
        } else {
            runCatching { resolver.openFileDescriptor(docUri, "wt") }.getOrNull()
                ?: resolver.openFileDescriptor(docUri, "rw")
        } ?: throw IOException("Unable to open SAF write descriptor for $ftpPath")

        val fos = FileOutputStream(pfd.fileDescriptor)
        try {
            if (offset > 0L) {
                fos.channel.position(offset)
            } else {
                runCatching { fos.channel.truncate(0L) }
            }
        } catch (e: IOException) {
            runCatching { fos.close() }
            runCatching { pfd.close() }
            throw e
        }

        return object : FilterOutputStream(fos) {
            override fun write(b: ByteArray, off: Int, len: Int) {
                fos.write(b, off, len)
            }

            override fun close() {
                try {
                    fos.flush()
                    fos.close()
                } finally {
                    runCatching { pfd.close() }
                }
            }
        }
    }

    override fun equals(other: Any?): Boolean {
        return other is SafFtpFile && other.ftpPath == ftpPath && other.treeUri == treeUri
    }

    override fun hashCode(): Int = 31 * ftpPath.hashCode() + treeUri.hashCode()

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val skipBuf = ByteArray(8192)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(skipBuf, 0, minOf(skipBuf.size.toLong(), remaining).toInt())
                if (read < 0) break
                remaining -= read
            }
        }
    }
}
