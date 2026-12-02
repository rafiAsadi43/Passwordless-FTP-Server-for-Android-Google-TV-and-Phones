package com.example.server

import android.content.Context
import android.os.Environment
import com.example.model.ServerState
import com.example.model.ServerStatus
import com.example.util.StorageUtils
import com.example.util.StorageVolumeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.apache.ftpserver.ConnectionConfigFactory
import org.apache.ftpserver.DataConnectionConfigurationFactory
import org.apache.ftpserver.FtpServer
import org.apache.ftpserver.FtpServerFactory
import org.apache.ftpserver.ftplet.DefaultFtplet
import org.apache.ftpserver.ftplet.FtpRequest
import org.apache.ftpserver.ftplet.FtpSession
import org.apache.ftpserver.ftplet.FtpletResult
import org.apache.ftpserver.listener.ListenerFactory
import org.apache.ftpserver.usermanager.impl.BaseUser
import org.apache.ftpserver.usermanager.impl.ConcurrentLoginPermission
import org.apache.ftpserver.usermanager.impl.TransferRatePermission
import org.apache.ftpserver.usermanager.impl.WritePermission
import java.io.File
import java.net.BindException
import java.util.concurrent.atomic.AtomicInteger

object FtpServerManager {

    private var ftpServer: FtpServer? = null
    private val activeConnectionCounter = AtomicInteger(0)

    private val _serverState = MutableStateFlow(ServerState())
    val serverState: StateFlow<ServerState> = _serverState.asStateFlow()

    fun updateNetworkInfo(ip: String?, isEthernet: Boolean, ifaceName: String?) {
        _serverState.value = _serverState.value.copy(
            ipAddress = ip,
            isEthernet = isEthernet,
            networkInterfaceName = ifaceName
        )
    }

    fun updateStoragePermission(hasPermission: Boolean) {
        _serverState.value = _serverState.value.copy(
            hasStoragePermission = hasPermission
        )
    }

    fun updateStorageVolumes(
        volumes: List<StorageVolumeInfo>,
        blockedPaths: List<String> = _serverState.value.blockedStoragePaths
    ) {
        val prevNames = _serverState.value.storageVolumes.map { it.ftpName }.toSet()
        val newNames = volumes.map { it.ftpName }.toSet()

        if (isRunning() && prevNames.isNotEmpty() && prevNames != newNames) {
            val added = newNames - prevNames
            val removed = prevNames - newNames
            added.forEach { FtpLogManager.log("Storage mounted: $it") }
            removed.forEach { FtpLogManager.log("Storage removed: $it") }
        }

        _serverState.value = _serverState.value.copy(
            storageVolumes = volumes,
            blockedStoragePaths = blockedPaths,
            rootDirectory = if (volumes.isEmpty()) "/sdcard" else "/"
        )
    }

    fun refreshStorageVolumes(context: Context): List<StorageVolumeInfo> {
        val scan = StorageUtils.scanStorageVolumes(context.applicationContext)
        updateStorageVolumes(scan.volumes, scan.blockedPaths)
        return scan.volumes
    }

    fun updateConfiguration(
        port: Int,
        startOnBoot: Boolean
    ) {
        _serverState.value = _serverState.value.copy(
            port = port,
            startOnBoot = startOnBoot
        )
    }

    @Synchronized
    fun start(
        port: Int,
        passivePortRange: String = "50000-50010",
        context: Context? = null,
        customRootDir: File? = null,
        volumesProvider: (() -> List<StorageVolumeInfo>)? = null
    ): Result<Unit> {
        if (ftpServer != null && !(ftpServer?.isStopped ?: true)) {
            return Result.success(Unit)
        }

        _serverState.value = _serverState.value.copy(
            status = ServerStatus.STARTING,
            port = port,
            username = "anonymous",
            password = "",
            errorMessage = null
        )

        try {
            val appContext = context?.applicationContext
            val effectiveVolumesProvider: () -> List<StorageVolumeInfo> = when {
                volumesProvider != null -> volumesProvider
                appContext != null -> {
                    { StorageUtils.getMountedVolumes(appContext) }
                }
                else -> {
                    val rootDir = customRootDir
                        ?: Environment.getExternalStorageDirectory()
                        ?: File("/sdcard")
                    if (!rootDir.exists()) {
                        rootDir.mkdirs()
                    }
                    {
                        listOf(
                            StorageVolumeInfo(
                                ftpName = "Internal Storage",
                                directory = rootDir,
                                label = "Internal Storage",
                                isRemovable = false,
                                totalBytes = rootDir.totalSpace,
                                availableBytes = rootDir.usableSpace
                            )
                        )
                    }
                }
            }

            val initialScan = if (volumesProvider == null && appContext != null) {
                StorageUtils.scanStorageVolumes(appContext)
            } else {
                com.example.util.StorageScanResult(effectiveVolumesProvider(), emptyList())
            }
            val initialVolumes = initialScan.volumes
            updateStorageVolumes(initialVolumes, initialScan.blockedPaths)

            val serverFactory = FtpServerFactory()

            // 1. Connection Configuration (Enable passwordless / anonymous logins)
            val ccFactory = ConnectionConfigFactory().apply {
                this.isAnonymousLoginEnabled = true
                this.maxAnonymousLogins = 100
                this.maxLogins = 100
                this.maxThreads = 16
            }
            serverFactory.connectionConfig = ccFactory.createConnectionConfig()

            // 2. Data Connection Configuration (Passive ports & buffers)
            val dcFactory = DataConnectionConfigurationFactory().apply {
                this.passivePorts = passivePortRange
                this.idleTime = 120
                val currentIp = _serverState.value.ipAddress
                if (!currentIp.isNullOrEmpty()) {
                    try {
                        this.passiveExternalAddress = currentIp
                    } catch (_: Exception) {
                    }
                }
            }

            // 3. Listener Configuration (Plain FTP, custom port)
            val listenerFactory = ListenerFactory().apply {
                this.port = port
                this.dataConnectionConfiguration = dcFactory.createDataConnectionConfiguration()
            }
            serverFactory.addListener("default", listenerFactory.createListener())

            // 4. Multi-Root FileSystem (Internal Storage + USB Pen Drives + SD Cards, including SAF grants)
            serverFactory.fileSystem = MultiRootFileSystemFactory(effectiveVolumesProvider, appContext)

            // 5. User Manager Configuration (Passwordless / Anonymous, full r/w, large files & resume supported)
            val anonymousUser = BaseUser().apply {
                this.name = "anonymous"
                this.password = ""
                this.homeDirectory = "/"
                this.authorities = mutableListOf(
                    WritePermission(),
                    ConcurrentLoginPermission(100, 100),
                    TransferRatePermission(0, 0)
                )
                this.maxIdleTime = 300
            }
            val userManager = InMemoryUserManager(anonymousUser)
            serverFactory.userManager = userManager

            // 6. Ftplet for Live Connection & Transfer Logging
            val ftplet = object : DefaultFtplet() {
                override fun onConnect(session: FtpSession): FtpletResult {
                    val count = activeConnectionCounter.incrementAndGet()
                    _serverState.value = _serverState.value.copy(activeConnections = count)
                    val clientIp = session.clientAddress?.address?.hostAddress ?: "Unknown"
                    FtpLogManager.log("Connected: $clientIp ($count active)")
                    return FtpletResult.DEFAULT
                }

                override fun onDisconnect(session: FtpSession): FtpletResult {
                    val count = (activeConnectionCounter.decrementAndGet()).coerceAtLeast(0)
                    _serverState.value = _serverState.value.copy(activeConnections = count)
                    val clientIp = session.clientAddress?.address?.hostAddress ?: "Unknown"
                    FtpLogManager.log("Disconnected: $clientIp")
                    return FtpletResult.DEFAULT
                }

                override fun onLogin(session: FtpSession, request: FtpRequest): FtpletResult {
                    val loginUser = session.user?.name ?: "anonymous"
                    FtpLogManager.log("Authenticated: passwordless ($loginUser)")
                    return FtpletResult.DEFAULT
                }

                override fun onDownloadStart(session: FtpSession, request: FtpRequest): FtpletResult {
                    FtpLogManager.log("Downloading: ${request.argument}")
                    return FtpletResult.DEFAULT
                }

                override fun onDownloadEnd(session: FtpSession, request: FtpRequest): FtpletResult {
                    FtpLogManager.log("Download complete: ${request.argument}")
                    return FtpletResult.DEFAULT
                }

                override fun onUploadStart(session: FtpSession, request: FtpRequest): FtpletResult {
                    FtpLogManager.log("Uploading: ${request.argument}")
                    return FtpletResult.DEFAULT
                }

                override fun onUploadEnd(session: FtpSession, request: FtpRequest): FtpletResult {
                    FtpLogManager.log("Upload complete: ${request.argument}")
                    return FtpletResult.DEFAULT
                }

                override fun onDeleteEnd(session: FtpSession, request: FtpRequest): FtpletResult {
                    FtpLogManager.log("Deleted: ${request.argument}")
                    return FtpletResult.DEFAULT
                }

                override fun onMkdirEnd(session: FtpSession, request: FtpRequest): FtpletResult {
                    FtpLogManager.log("Created folder: ${request.argument}")
                    return FtpletResult.DEFAULT
                }

                override fun onRmdirEnd(session: FtpSession, request: FtpRequest): FtpletResult {
                    FtpLogManager.log("Removed folder: ${request.argument}")
                    return FtpletResult.DEFAULT
                }
            }

            serverFactory.ftplets = hashMapOf("liveLogger" to ftplet)

            val server = serverFactory.createServer()
            server.start()
            ftpServer = server

            _serverState.value = _serverState.value.copy(
                status = ServerStatus.RUNNING,
                port = port,
                username = "anonymous",
                password = "",
                rootDirectory = "/",
                storageVolumes = initialVolumes,
                errorMessage = null
            )

            val shareSummary = initialVolumes.joinToString(", ") { it.ftpName }
            FtpLogManager.log("FTP Server started on port $port (Sharing: $shareSummary)")
            if (initialScan.blockedPaths.isNotEmpty()) {
                FtpLogManager.log(
                    "External drive(s) blocked by Android permissions (${initialScan.blockedPaths.joinToString()}). Grant All Files Access and force-stop/reopen app."
                )
            }
            return Result.success(Unit)
        } catch (e: Exception) {
            val friendlyMsg = when {
                e is BindException || e.cause is BindException -> "Port $port is already in use by another service."
                e.message?.contains("permission", ignoreCase = true) == true -> "Storage or socket permission denied."
                else -> e.message ?: "Failed to start FTP server."
            }
            FtpLogManager.log("Start failed: $friendlyMsg")
            _serverState.value = _serverState.value.copy(
                status = ServerStatus.ERROR,
                errorMessage = friendlyMsg
            )
            return Result.failure(e)
        }
    }

    @Synchronized
    fun stop() {
        val currentServer = ftpServer
        if (currentServer == null && _serverState.value.status == ServerStatus.STOPPED) {
            return
        }
        try {
            currentServer?.let {
                if (!it.isStopped) {
                    it.stop()
                }
            }
            FtpLogManager.log("FTP Server stopped.")
        } catch (e: Exception) {
            e.printStackTrace()
            FtpLogManager.log("Error stopping server: ${e.javaClass.simpleName}: ${e.message}")
        } finally {
            ftpServer = null
            activeConnectionCounter.set(0)
            _serverState.value = _serverState.value.copy(
                status = ServerStatus.STOPPED,
                activeConnections = 0,
                errorMessage = null
            )
        }
    }

    fun isRunning(): Boolean {
        return ftpServer != null && !(ftpServer?.isStopped ?: true)
    }
}
