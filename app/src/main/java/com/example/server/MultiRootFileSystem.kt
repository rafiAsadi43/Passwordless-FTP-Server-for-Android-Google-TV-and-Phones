package com.example.server

import android.content.Context
import com.example.util.StorageVolumeInfo
import org.apache.ftpserver.ftplet.FileSystemFactory
import org.apache.ftpserver.ftplet.FileSystemView
import org.apache.ftpserver.ftplet.FtpException
import org.apache.ftpserver.ftplet.FtpFile
import org.apache.ftpserver.ftplet.User
import org.apache.ftpserver.usermanager.impl.WriteRequest
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile

class MultiRootFileSystemFactory(
    private val volumesProvider: () -> List<StorageVolumeInfo>,
    private val context: Context? = null
) : FileSystemFactory {

    @Throws(FtpException::class)
    override fun createFileSystemView(user: User): FileSystemView {
        return MultiRootFileSystemView(user, volumesProvider, context)
    }
}

class MultiRootFileSystemView(
    private val user: User,
    private val volumesProvider: () -> List<StorageVolumeInfo>,
    private val context: Context? = null
) : FileSystemView {

    private var currDir: String = "/"

    override fun getHomeDirectory(): FtpFile {
        return VirtualRootFtpFile(user, volumesProvider, context)
    }

    override fun getWorkingDirectory(): FtpFile {
        return getFile(currDir)
    }

    override fun changeWorkingDirectory(dir: String): Boolean {
        val target = getFile(dir)
        if (target.doesExist() && target.isDirectory) {
            currDir = target.absolutePath
            return true
        }
        return false
    }

    override fun getFile(file: String): FtpFile {
        val normalized = normalizePath(currDir, file)
        if (normalized == "/") {
            return VirtualRootFtpFile(user, volumesProvider, context)
        }

        val trimmed = normalized.removePrefix("/")
        val slashIndex = trimmed.indexOf('/')
        val volumeName = if (slashIndex == -1) trimmed else trimmed.substring(0, slashIndex)
        val subPath = if (slashIndex == -1) "" else trimmed.substring(slashIndex + 1)

        val volumes = volumesProvider()
        val matchedVolume = volumes.firstOrNull { it.ftpName == volumeName }
            ?: volumes.firstOrNull { it.ftpName.equals(volumeName, ignoreCase = true) }

        if (matchedVolume == null) {
            return NonExistentFtpFile(normalized, user)
        }

        if (matchedVolume.safTreeUri != null && context != null) {
            return SafVolumeResolver.resolve(
                context = context,
                treeUri = matchedVolume.safTreeUri,
                ftpVolumeName = matchedVolume.ftpName,
                subPath = subPath,
                user = user
            )
        }

        if (subPath.isEmpty()) {
            return RealFtpFile(
                ftpPath = "/${matchedVolume.ftpName}",
                file = matchedVolume.directory,
                volumeRoot = matchedVolume.directory,
                isVolumeRoot = true,
                user = user
            )
        }

        val physicalTarget = File(matchedVolume.directory, subPath)
        if (!isInsideRoot(matchedVolume.directory, physicalTarget)) {
            return NonExistentFtpFile(normalized, user)
        }

        return RealFtpFile(
            ftpPath = "/${matchedVolume.ftpName}/$subPath",
            file = physicalTarget,
            volumeRoot = matchedVolume.directory,
            isVolumeRoot = false,
            user = user
        )
    }

    override fun isRandomAccessible(): Boolean = true

    override fun dispose() {
        // Nothing to dispose
    }

    private fun normalizePath(baseDir: String, input: String): String {
        val raw = input.replace('\\', '/')
        val combined = if (raw.startsWith("/")) raw else "$baseDir/$raw"
        val parts = ArrayDeque<String>()
        for (segment in combined.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(segment)
            }
        }
        return if (parts.isEmpty()) "/" else "/" + parts.joinToString("/")
    }

    private fun isInsideRoot(root: File, target: File): Boolean {
        return try {
            val rootCanonical = root.canonicalPath
            val targetCanonical = target.canonicalPath
            targetCanonical == rootCanonical || targetCanonical.startsWith("$rootCanonical${File.separator}")
        } catch (_: Exception) {
            false
        }
    }
}

class VirtualRootFtpFile(
    private val user: User,
    private val volumesProvider: () -> List<StorageVolumeInfo>,
    private val context: Context? = null
) : FtpFile {

    override fun getAbsolutePath(): String = "/"

    override fun getName(): String = "/"

    override fun isHidden(): Boolean = false

    override fun isDirectory(): Boolean = true

    override fun isFile(): Boolean = false

    override fun doesExist(): Boolean = true

    override fun isReadable(): Boolean = true

    override fun isWritable(): Boolean = false

    override fun isRemovable(): Boolean = false

    override fun getOwnerName(): String = user.name ?: "anonymous"

    override fun getGroupName(): String = "tv"

    override fun getLinkCount(): Int = 3

    override fun getLastModified(): Long {
        return volumesProvider().maxOfOrNull { it.directory.lastModified() } ?: 0L
    }

    override fun setLastModified(time: Long): Boolean = false

    override fun getSize(): Long = 0L

    override fun getPhysicalFile(): Any? = null

    override fun mkdir(): Boolean = false

    override fun delete(): Boolean = false

    override fun move(destination: FtpFile): Boolean = false

    override fun listFiles(): List<FtpFile> {
        return volumesProvider().map { vol ->
            if (vol.safTreeUri != null && context != null) {
                SafVolumeResolver.resolve(
                    context = context,
                    treeUri = vol.safTreeUri,
                    ftpVolumeName = vol.ftpName,
                    subPath = "",
                    user = user
                )
            } else {
                RealFtpFile(
                    ftpPath = "/${vol.ftpName}",
                    file = vol.directory,
                    volumeRoot = vol.directory,
                    isVolumeRoot = true,
                    user = user
                )
            }
        }
    }

    @Throws(IOException::class)
    override fun createOutputStream(offset: Long): OutputStream {
        throw IOException("Cannot write directly to root; open a storage volume folder first.")
    }

    @Throws(IOException::class)
    override fun createInputStream(offset: Long): InputStream {
        throw IOException("Root is a directory.")
    }

    override fun equals(other: Any?): Boolean = other is VirtualRootFtpFile
    override fun hashCode(): Int = "/".hashCode()
}

class RealFtpFile(
    private val ftpPath: String,
    val file: File,
    private val volumeRoot: File,
    val isVolumeRoot: Boolean,
    private val user: User
) : FtpFile {

    override fun getAbsolutePath(): String = ftpPath

    override fun getName(): String {
        if (ftpPath == "/") return "/"
        return ftpPath.substringAfterLast('/')
    }

    override fun isHidden(): Boolean = !isVolumeRoot && file.isHidden

    override fun isDirectory(): Boolean = file.isDirectory

    override fun isFile(): Boolean = file.isFile

    override fun doesExist(): Boolean = file.exists()

    override fun isReadable(): Boolean = file.canRead()

    override fun isWritable(): Boolean {
        if (user.authorize(WriteRequest(ftpPath)) == null) {
            return false
        }
        if (file.exists()) {
            return file.canWrite()
        }
        // For new files/folders about to be created, check nearest existing ancestor within volume
        val rootCanonical = try {
            volumeRoot.canonicalPath
        } catch (_: Exception) {
            volumeRoot.absolutePath
        }
        var current: File? = file.parentFile
        while (current != null) {
            val currentCanonical = try {
                current.canonicalPath
            } catch (_: Exception) {
                current.absolutePath
            }
            if (current.exists()) {
                return current.canWrite()
            }
            if (currentCanonical == rootCanonical) {
                break
            }
            current = current.parentFile
        }
        return false
    }

    override fun isRemovable(): Boolean {
        if (isVolumeRoot) return false
        return isWritable()
    }

    override fun getOwnerName(): String = user.name ?: "anonymous"

    override fun getGroupName(): String = "tv"

    override fun getLinkCount(): Int = if (file.isDirectory) 3 else 1

    override fun getLastModified(): Long = file.lastModified()

    override fun setLastModified(time: Long): Boolean = file.setLastModified(time)

    override fun getSize(): Long = if (file.isFile) file.length() else 0L

    override fun getPhysicalFile(): Any = file

    override fun mkdir(): Boolean {
        if (isVolumeRoot) return false
        if (user.authorize(WriteRequest(ftpPath)) == null) return false
        return file.mkdir()
    }

    override fun delete(): Boolean {
        if (isVolumeRoot) return false
        if (user.authorize(WriteRequest(ftpPath)) == null) return false
        return file.delete()
    }

    override fun move(destination: FtpFile): Boolean {
        if (isVolumeRoot) return false
        if (user.authorize(WriteRequest(ftpPath)) == null) return false
        if (destination !is RealFtpFile || destination.isVolumeRoot) return false
        if (destination.doesExist()) return false
        return file.renameTo(destination.file)
    }

    override fun listFiles(): List<FtpFile>? {
        if (!file.isDirectory) return null
        val children = file.listFiles() ?: return emptyList()
        return children
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            .map { child ->
                RealFtpFile(
                    ftpPath = "$ftpPath/${child.name}",
                    file = child,
                    volumeRoot = volumeRoot,
                    isVolumeRoot = false,
                    user = user
                )
            }
    }

    @Throws(IOException::class)
    override fun createOutputStream(offset: Long): OutputStream {
        if (!isWritable) {
            throw IOException("No write permission: $ftpPath")
        }
        val raf = RandomAccessFile(file, "rw")
        try {
            if (offset > 0L) {
                raf.seek(offset)
            } else {
                raf.setLength(0L)
            }
        } catch (e: IOException) {
            raf.close()
            throw e
        }

        return object : OutputStream() {
            override fun write(b: Int) {
                raf.write(b)
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                raf.write(b, off, len)
            }

            override fun flush() {
                // RandomAccessFile writes directly
            }

            override fun close() {
                raf.close()
            }
        }
    }

    @Throws(IOException::class)
    override fun createInputStream(offset: Long): InputStream {
        val raf = RandomAccessFile(file, "r")
        try {
            if (offset > 0L) {
                raf.seek(offset)
            }
        } catch (e: IOException) {
            raf.close()
            throw e
        }

        return object : InputStream() {
            override fun read(): Int = raf.read()

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                return raf.read(b, off, len)
            }

            override fun available(): Int {
                val remaining = (raf.length() - raf.filePointer).coerceAtLeast(0L)
                return remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }

            override fun close() {
                raf.close()
            }
        }
    }

    override fun equals(other: Any?): Boolean {
        return other is RealFtpFile && other.ftpPath == ftpPath
    }

    override fun hashCode(): Int = ftpPath.hashCode()
}

class NonExistentFtpFile(
    private val ftpPath: String,
    private val user: User
) : FtpFile {
    override fun getAbsolutePath(): String = ftpPath
    override fun getName(): String = ftpPath.substringAfterLast('/')
    override fun isHidden(): Boolean = false
    override fun isDirectory(): Boolean = false
    override fun isFile(): Boolean = false
    override fun doesExist(): Boolean = false
    override fun isReadable(): Boolean = false
    override fun isWritable(): Boolean = false
    override fun isRemovable(): Boolean = false
    override fun getOwnerName(): String = user.name ?: "anonymous"
    override fun getGroupName(): String = "tv"
    override fun getLinkCount(): Int = 0
    override fun getLastModified(): Long = 0L
    override fun setLastModified(time: Long): Boolean = false
    override fun getSize(): Long = 0L
    override fun getPhysicalFile(): Any? = null
    override fun mkdir(): Boolean = false
    override fun delete(): Boolean = false
    override fun move(destination: FtpFile): Boolean = false
    override fun listFiles(): List<FtpFile>? = null

    @Throws(IOException::class)
    override fun createOutputStream(offset: Long): OutputStream {
        throw IOException("Storage volume or path does not exist: $ftpPath")
    }

    @Throws(IOException::class)
    override fun createInputStream(offset: Long): InputStream {
        throw IOException("File does not exist: $ftpPath")
    }
}
