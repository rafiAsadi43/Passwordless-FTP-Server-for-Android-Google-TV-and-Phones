package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.model.ServerStatus
import com.example.server.FtpServerManager
import com.example.util.AppPreferences
import com.example.util.NetworkUtils
import com.example.util.StorageUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.system.exitProcess

class FtpService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var isShuttingDown = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        acquireLocks()
        observeNetwork()
        observeStorage()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START

        when (action) {
            ACTION_STOP -> {
                stopServerAndSelf(terminateApp = false)
                return START_NOT_STICKY
            }
            ACTION_STOP_AND_EXIT -> {
                stopServerAndSelf(terminateApp = true)
                return START_NOT_STICKY
            }
            ACTION_START -> {
                isShuttingDown = false
                startFtpServer()
            }
        }

        // Foreground priority keeps the service alive while running; START_NOT_STICKY ensures
        // Android never resurrects the process after the user clicks "Stop Server".
        return START_NOT_STICKY
    }

    private fun startFtpServer() {
        val prefs = AppPreferences(this)
        val port = prefs.port
        val passivePorts = prefs.passivePortRange

        val netInfo = NetworkUtils.getLocalNetworkInfo()
        FtpServerManager.updateNetworkInfo(netInfo.ipAddress, netInfo.isEthernet, netInfo.interfaceName)

        val notification = buildNotification(
            title = "FTP Server Running",
            content = "ftp://${netInfo.ipAddress ?: "0.0.0.0"}:$port | Passwordless"
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        serviceScope.launch(Dispatchers.IO) {
            FtpServerManager.start(
                port = port,
                passivePortRange = passivePorts,
                context = applicationContext
            )
        }
    }

    private fun stopServerAndSelf(terminateApp: Boolean) {
        if (isShuttingDown && !terminateApp) return
        isShuttingDown = true

        // Run socket/server teardown on a dedicated non-cancellable thread so onDestroy()'s
        // serviceScope.cancel() never aborts teardown or process termination.
        Thread({
            FtpServerManager.stop()
            mainHandler.post {
                releaseLocks()
                ServiceCompat.stopForeground(this@FtpService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()

                if (terminateApp) {
                    val exitIntent = Intent(ACTION_TERMINATE_APP).setPackage(packageName)
                    sendBroadcast(exitIntent)
                    mainHandler.postDelayed({
                        Process.killProcess(Process.myPid())
                        exitProcess(0)
                    }, 200L)
                }
            }
        }, "FtpShutdownThread").start()
    }

    private fun acquireLocks() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TVFTP:ServerWakeLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
        }

        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "TVFTP:ServerWifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseLocks() {
        try {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
            wakeLock = null
        } catch (_: Exception) {
        }

        try {
            wifiLock?.let {
                if (it.isHeld) it.release()
            }
            wifiLock = null
        } catch (_: Exception) {
        }
    }

    private fun observeNetwork() {
        serviceScope.launch {
            NetworkUtils.observeNetwork(this@FtpService).collectLatest { netInfo ->
                FtpServerManager.updateNetworkInfo(
                    ip = netInfo.ipAddress,
                    isEthernet = netInfo.isEthernet,
                    ifaceName = netInfo.interfaceName
                )
                if (FtpServerManager.serverState.value.status == ServerStatus.RUNNING) {
                    val prefs = AppPreferences(this@FtpService)
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(
                        NOTIFICATION_ID,
                        buildNotification(
                            title = "FTP Server Running",
                            content = "ftp://${netInfo.ipAddress ?: "0.0.0.0"}:${prefs.port} | Passwordless"
                        )
                    )
                }
            }
        }
    }

    private fun observeStorage() {
        serviceScope.launch {
            StorageUtils.observeStorageChanges(this@FtpService).collectLatest {
                FtpServerManager.refreshStorageVolumes(this@FtpService)
            }
        }
    }

    private fun buildNotification(title: String, content: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FtpService::class.java).apply {
            action = ACTION_STOP_AND_EXIT
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_app_icon)
            .setOngoing(true)
            .setContentIntent(contentPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Server", stopPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TV FTP Server",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows FTP server active status and connection info"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        releaseLocks()
        if (!isShuttingDown && FtpServerManager.isRunning()) {
            Thread({ FtpServerManager.stop() }, "FtpDestroyStopThread").start()
        }
    }

    companion object {
        const val ACTION_START = "com.example.service.action.START"
        const val ACTION_STOP = "com.example.service.action.STOP"
        const val ACTION_STOP_AND_EXIT = "com.example.service.action.STOP_AND_EXIT"
        const val ACTION_TERMINATE_APP = "com.example.action.TERMINATE_APP"
        private const val CHANNEL_ID = "tv_ftp_server_channel"
        private const val NOTIFICATION_ID = 2121

        fun start(context: Context) {
            val intent = Intent(context, FtpService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FtpService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun stopAndExit(context: Context) {
            val intent = Intent(context, FtpService::class.java).apply {
                action = ACTION_STOP_AND_EXIT
            }
            context.startService(intent)
        }
    }
}
