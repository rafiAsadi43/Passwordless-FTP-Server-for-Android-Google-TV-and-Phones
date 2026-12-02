package com.example.model

import com.example.util.StorageVolumeInfo

enum class ServerStatus {
    STOPPED,
    STARTING,
    RUNNING,
    ERROR
}

data class ServerState(
    val status: ServerStatus = ServerStatus.STOPPED,
    val ipAddress: String? = null,
    val networkInterfaceName: String? = null,
    val isEthernet: Boolean = false,
    val port: Int = 2121,
    val username: String = "tv",
    val password: String = "",
    val errorMessage: String? = null,
    val activeConnections: Int = 0,
    val hasStoragePermission: Boolean = false,
    val startOnBoot: Boolean = false,
    val rootDirectory: String = "/",
    val storageVolumes: List<StorageVolumeInfo> = emptyList(),
    val blockedStoragePaths: List<String> = emptyList()
) {
    val ftpUrl: String
        get() = if (ipAddress != null) "ftp://$ipAddress:$port" else "ftp://<tv-ip>:$port"
}
