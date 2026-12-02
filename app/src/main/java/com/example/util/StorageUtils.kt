package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.File
import java.util.Locale

data class StorageVolumeInfo(
    val ftpName: String,
    val directory: File,
    val label: String,
    val isRemovable: Boolean,
    val totalBytes: Long,
    val availableBytes: Long,
    val safTreeUri: Uri? = null,
    val volumeUuid: String? = null
)

data class StorageScanResult(
    val volumes: List<StorageVolumeInfo>,
    val blockedPaths: List<String> = emptyList()
)

private data class PersistedSafGrant(
    val uri: Uri,
    val treeDocId: String,
    val volumeId: String
)

object StorageUtils {

    private val SUPPORTED_MOUNT_FS = setOf(
        "vfat", "fat", "fat32", "msdos", "exfat", "texfat", "sdfat",
        "ntfs", "ntfs3", "fuseblk", "fuse", "sdcardfs", "esdfs",
        "ext4", "ext3", "ext2", "f2fs"
    )

    fun getMountedVolumes(context: Context): List<StorageVolumeInfo> {
        return scanStorageVolumes(context).volumes
    }

    fun scanStorageVolumes(context: Context): StorageScanResult {
        val volumes = mutableListOf<StorageVolumeInfo>()
        val blockedPaths = mutableListOf<String>()
        val seenCanonicalPaths = mutableSetOf<String>()
        val seenLeafIds = mutableSetOf<String>()
        val seenBlockedLeafIds = mutableSetOf<String>()
        val usedFtpNames = mutableSetOf<String>()

        val persistedSafGrants = getPersistedSafGrants(context)
        val matchedSafUris = mutableSetOf<Uri>()

        val primaryDir = Environment.getExternalStorageDirectory() ?: File("/storage/emulated/0")
        val primaryCanonical = try {
            primaryDir.canonicalPath
        } catch (_: Exception) {
            primaryDir.absolutePath
        }

        fun canBrowseDirectory(dir: File): Boolean {
            if (!dir.exists() || !dir.isDirectory) return false
            if (dir.canRead()) return true
            return try {
                dir.listFiles() != null
            } catch (_: Exception) {
                false
            }
        }

        fun findMatchingSafUri(dir: File, leafId: String?): Uri? {
            val candidates = listOfNotNull(leafId, dir.name)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            for (grant in persistedSafGrants) {
                val matchesVolume = candidates.any {
                    grant.volumeId.equals(it, ignoreCase = true)
                }
                if (matchesVolume && isSafTreeAccessible(context, grant.uri)) {
                    return grant.uri
                }
            }
            return null
        }

        fun allocateUniqueName(preferredName: String): String {
            val baseName = sanitizeFtpName(preferredName)
            var uniqueName = baseName
            var suffix = 2
            while (!usedFtpNames.add(uniqueName)) {
                uniqueName = "$baseName ($suffix)"
                suffix++
            }
            return uniqueName
        }

        fun addVolumeIfValid(
            dir: File?,
            preferredName: String,
            label: String,
            isRemovable: Boolean,
            dedupeLeafId: String? = null
        ) {
            if (dir == null || !dir.exists() || !dir.isDirectory) return
            val canonical = try {
                dir.canonicalPath
            } catch (_: Exception) {
                dir.absolutePath
            }
            if (!seenCanonicalPaths.add(canonical)) return

            if (isRemovable && canonical == primaryCanonical) return

            if (dedupeLeafId != null && dedupeLeafId in seenLeafIds) {
                return
            }

            var resolvedSafUri: Uri? = null
            if (!canBrowseDirectory(dir)) {
                if (isRemovable) {
                    val safUri = findMatchingSafUri(dir, dedupeLeafId)
                    if (safUri != null) {
                        resolvedSafUri = safUri
                        matchedSafUris.add(safUri)
                    } else {
                        val isNewLeaf = dedupeLeafId == null || seenBlockedLeafIds.add(dedupeLeafId)
                        if (isNewLeaf && canonical !in blockedPaths) {
                            blockedPaths.add(canonical)
                        }
                        return
                    }
                } else {
                    return
                }
            }

            if (dedupeLeafId != null) {
                seenLeafIds.add(dedupeLeafId)
            }

            val uniqueName = allocateUniqueName(preferredName)
            val (free, total) = getStatFsBytes(dir)
            volumes.add(
                StorageVolumeInfo(
                    ftpName = uniqueName,
                    directory = dir,
                    label = label,
                    isRemovable = isRemovable,
                    totalBytes = total,
                    availableBytes = free,
                    safTreeUri = resolvedSafUri,
                    volumeUuid = dedupeLeafId ?: dir.name
                )
            )
        }

        // 1. Primary Internal Shared Storage
        addVolumeIfValid(
            dir = primaryDir,
            preferredName = "Internal Storage",
            label = "Internal Storage",
            isRemovable = false
        )

        // 2. Discover all volumes via StorageManager (USB pen drives, SD cards, external HDDs)
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        if (storageManager != null) {
            try {
                for (sv in storageManager.storageVolumes) {
                    val state = sv.state
                    if (state != Environment.MEDIA_MOUNTED &&
                        state != Environment.MEDIA_MOUNTED_READ_ONLY
                    ) {
                        continue
                    }

                    val dir: File? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        sv.directory
                    } else {
                        try {
                            val method = sv.javaClass.getMethod("getPathFile")
                            method.invoke(sv) as? File
                        } catch (_: Exception) {
                            try {
                                val pathMethod = sv.javaClass.getMethod("getPath")
                                (pathMethod.invoke(sv) as? String)?.let { File(it) }
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }

                    if (dir != null) {
                        val desc = try {
                            sv.getDescription(context)?.takeIf { it.isNotBlank() }
                        } catch (_: Exception) {
                            null
                        }
                        val removable = sv.isRemovable || !sv.isPrimary
                        val name = when {
                            sv.isPrimary -> "Internal Storage"
                            desc != null -> "$desc (${dir.name})"
                            else -> "USB Storage (${dir.name})"
                        }
                        addVolumeIfValid(
                            dir = dir,
                            preferredName = name,
                            label = desc ?: dir.name,
                            isRemovable = removable,
                            dedupeLeafId = if (removable) dir.name else null
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }

        // 3. Fallback via getExternalFilesDirs (catches mounted USB/SD roots on older/custom Android TVs)
        try {
            val externalAppDirs = context.getExternalFilesDirs(null)
            for (appDir in externalAppDirs) {
                if (appDir == null) continue
                val absPath = appDir.absolutePath
                val markerIndex = absPath.indexOf("/Android/data/")
                if (markerIndex > 0) {
                    val rootDir = File(absPath.substring(0, markerIndex))
                    addVolumeIfValid(
                        dir = rootDir,
                        preferredName = "External (${rootDir.name})",
                        label = "External (${rootDir.name})",
                        isRemovable = true,
                        dedupeLeafId = rootDir.name
                    )
                }
            }
        } catch (_: Exception) {
        }

        // 4. Parse /proc/mounts to catch OEM Android TV USB/SD mount points (/storage/..., /mnt/usb..., /mnt/media_rw/...)
        try {
            val mountCandidates = readMountCandidates()
            val sortedCandidates = mountCandidates.sortedBy { path ->
                when {
                    path.startsWith("/storage/") -> 0
                    path.startsWith("/mnt/media_rw/") -> 2
                    else -> 1
                }
            }
            for (mountPath in sortedCandidates) {
                val dir = File(mountPath)
                val leaf = dir.name.ifEmpty { "USB" }
                addVolumeIfValid(
                    dir = dir,
                    preferredName = "External ($leaf)",
                    label = "External ($leaf)",
                    isRemovable = true,
                    dedupeLeafId = leaf
                )
            }
        } catch (_: Exception) {
        }

        // 5. Fallback direct scan of /storage for mounted UUID volumes
        try {
            val storageRoot = File("/storage")
            val children = storageRoot.listFiles()
            if (children != null) {
                for (child in children) {
                    val name = child.name
                    if (name == "emulated" || name == "self" || name.startsWith(".")) continue
                    if (child.isDirectory) {
                        addVolumeIfValid(
                            dir = child,
                            preferredName = "External ($name)",
                            label = "External ($name)",
                            isRemovable = true,
                            dedupeLeafId = name
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }

        // 6. Include any other persisted SAF tree grants (e.g. user-selected USB/SD folders not matched above)
        for (grant in persistedSafGrants) {
            if (grant.uri in matchedSafUris) continue
            if (!isSafTreeAccessible(context, grant.uri)) continue
            if (grant.volumeId.isNotEmpty() && grant.volumeId in seenLeafIds && grant.treeDocId == "${grant.volumeId}:") {
                continue
            }

            val displayName = getSafDisplayName(context, grant.uri, grant.treeDocId)
            val ftpName = allocateUniqueName(displayName)
            val guessDir = if (grant.volumeId.isNotEmpty()) File("/storage/${grant.volumeId}") else File("/sdcard")
            val (free, total) = if (guessDir.exists()) getStatFsBytes(guessDir) else Pair(0L, 0L)

            volumes.add(
                StorageVolumeInfo(
                    ftpName = ftpName,
                    directory = guessDir,
                    label = displayName,
                    isRemovable = true,
                    totalBytes = total,
                    availableBytes = free,
                    safTreeUri = grant.uri,
                    volumeUuid = grant.volumeId.ifEmpty { null }
                )
            )
            if (grant.volumeId.isNotEmpty()) {
                seenLeafIds.add(grant.volumeId)
                blockedPaths.removeAll { it.endsWith("/${grant.volumeId}") }
            }
        }

        return StorageScanResult(
            volumes = volumes,
            blockedPaths = blockedPaths
        )
    }

    fun createVolumePickerIntent(context: Context, targetPathOrUuid: String? = null): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            if (sm != null) {
                val targetLeaf = targetPathOrUuid?.substringAfterLast('/')?.trim()
                val removableVolumes = sm.storageVolumes.filter { sv ->
                    !sv.isPrimary && (
                        sv.state == Environment.MEDIA_MOUNTED ||
                            sv.state == Environment.MEDIA_MOUNTED_READ_ONLY
                        )
                }

                val preferredVolume = removableVolumes.firstOrNull { sv ->
                    val volUuid = sv.uuid
                    val volDirName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        sv.directory?.name
                    } else {
                        null
                    }
                    !targetLeaf.isNullOrEmpty() && (
                        volUuid.equals(targetLeaf, ignoreCase = true) ||
                            volDirName.equals(targetLeaf, ignoreCase = true)
                        )
                } ?: removableVolumes.firstOrNull()

                val volumeIntent = preferredVolume?.createOpenDocumentTreeIntent()
                if (volumeIntent != null) {
                    volumeIntent.addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    )
                    return volumeIntent
                }
            }
        }

        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
    }

    private fun getPersistedSafGrants(context: Context): List<PersistedSafGrant> {
        val result = mutableListOf<PersistedSafGrant>()
        try {
            val perms = context.contentResolver.persistedUriPermissions
            for (perm in perms) {
                if (!perm.isReadPermission) continue
                val uri = perm.uri ?: continue
                val treeDocId = try {
                    DocumentsContract.getTreeDocumentId(uri)
                } catch (_: Exception) {
                    continue
                }
                val volId = treeDocId.substringBefore(':', missingDelimiterValue = "")
                result.add(
                    PersistedSafGrant(
                        uri = uri,
                        treeDocId = treeDocId,
                        volumeId = volId
                    )
                )
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun isSafTreeAccessible(context: Context, treeUri: Uri): Boolean {
        return try {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun getSafDisplayName(context: Context, treeUri: Uri, treeDocId: String): String {
        val queried = try {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
        val volId = treeDocId.substringBefore(':', missingDelimiterValue = "")
        return when {
            !queried.isNullOrBlank() && volId.isNotBlank() && !queried.contains(volId) -> "$queried ($volId)"
            !queried.isNullOrBlank() -> queried
            volId.isNotBlank() -> "External ($volId)"
            else -> "External USB"
        }
    }

    internal fun parseMountLines(lines: Sequence<String>): List<String> {
        val candidates = mutableListOf<String>()
        for (line in lines) {
            val parts = line.trim().split(' ')
            if (parts.size < 3) continue

            val rawMountPoint = parts[1].replace("\\040", " ")
            val fsType = parts[2].lowercase(Locale.US)
            if (fsType !in SUPPORTED_MOUNT_FS) continue

            if (!isCandidateExternalMount(rawMountPoint)) continue
            if (rawMountPoint !in candidates) {
                candidates.add(rawMountPoint)
            }
        }
        return candidates
    }

    private fun readMountCandidates(): List<String> {
        val mountsFile = File("/proc/mounts")
        if (!mountsFile.exists() || !mountsFile.canRead()) return emptyList()
        return mountsFile.useLines { lines -> parseMountLines(lines) }
    }

    private fun isCandidateExternalMount(path: String): Boolean {
        if (path == "/" || path == "/storage" || path == "/mnt") return false
        if (path.contains("/Android/data") || path.contains("/Android/obb")) return false
        if (path.startsWith("/storage/emulated") || path.startsWith("/storage/self")) return false

        val blockedMntPrefixes = listOf(
            "/mnt/runtime",
            "/mnt/user",
            "/mnt/pass_through",
            "/mnt/installer",
            "/mnt/androidwritable",
            "/mnt/vendor",
            "/mnt/product",
            "/mnt/asec",
            "/mnt/obb",
            "/mnt/secure",
            "/mnt/shell",
            "/mnt/expand",
            "/mnt/staging"
        )
        if (blockedMntPrefixes.any { path.startsWith(it) }) return false

        return path.startsWith("/storage/") ||
            path.startsWith("/mnt/media_rw/") ||
            path.startsWith("/mnt/usb") ||
            path.startsWith("/mnt/udisk") ||
            path.startsWith("/mnt/sdcard") ||
            path.startsWith("/mnt/ext") ||
            path.startsWith("/mnt/sata")
    }

    fun observeStorageChanges(context: Context): Flow<List<StorageVolumeInfo>> = callbackFlow {
        trySend(getMountedVolumes(context))

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                trySend(getMountedVolumes(context))
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
        } catch (_: Exception) {
        }

        awaitClose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
        }
    }

    private fun sanitizeFtpName(raw: String): String {
        val cleaned = raw
            .replace("/", "-")
            .replace("\\", "-")
            .replace("\u0000", "")
            .trim()
        return cleaned.ifEmpty { "Storage" }
    }

    private fun getStatFsBytes(dir: File): Pair<Long, Long> {
        return try {
            val stat = StatFs(dir.path)
            val free = stat.availableBlocksLong * stat.blockSizeLong
            val total = stat.blockCountLong * stat.blockSizeLong
            Pair(free, total)
        } catch (_: Exception) {
            Pair(0L, 0L)
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "--"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        val tb = gb * 1024.0
        return when {
            bytes >= tb -> String.format(Locale.US, "%.2f TB", bytes / tb)
            bytes >= gb -> String.format(Locale.US, "%.1f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.0f MB", bytes / mb)
            else -> String.format(Locale.US, "%.0f KB", bytes / kb)
        }
    }
}
