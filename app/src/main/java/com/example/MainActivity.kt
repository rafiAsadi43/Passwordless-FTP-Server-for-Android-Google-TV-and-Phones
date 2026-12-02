package com.example

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.model.ServerStatus
import com.example.server.FtpServerManager
import com.example.service.FtpService
import com.example.ui.MainTvScreen
import com.example.ui.TvBackground
import com.example.ui.TvFtpTheme
import com.example.util.AppPreferences
import com.example.util.NetworkUtils
import com.example.util.StorageUtils
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var preferences: AppPreferences

    private val exitReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == FtpService.ACTION_TERMINATE_APP) {
                finishAndRemoveTask()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        preferences = AppPreferences(this)

        ContextCompat.registerReceiver(
            this,
            exitReceiver,
            IntentFilter(FtpService.ACTION_TERMINATE_APP),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        // Initialize server manager with stored preferences
        FtpServerManager.updateConfiguration(
            port = preferences.port,
            startOnBoot = preferences.startOnBoot
        )

        // Check storage permission & initial volumes
        val hasStorage = checkHasStoragePermission()
        FtpServerManager.updateStoragePermission(hasStorage)
        FtpServerManager.refreshStorageVolumes(this)

        // Observe network changes in lifecycleScope
        lifecycleScope.launch {
            NetworkUtils.observeNetwork(this@MainActivity).collectLatest { netInfo ->
                FtpServerManager.updateNetworkInfo(
                    ip = netInfo.ipAddress,
                    isEthernet = netInfo.isEthernet,
                    ifaceName = netInfo.interfaceName
                )
            }
        }

        // Observe external USB/SD storage mount/unmount changes
        lifecycleScope.launch {
            StorageUtils.observeStorageChanges(this@MainActivity).collectLatest {
                FtpServerManager.refreshStorageVolumes(this@MainActivity)
            }
        }

        setContent {
            val serverState by FtpServerManager.serverState.collectAsState()

            val storagePermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) {
                FtpServerManager.updateStoragePermission(checkHasStoragePermission())
                FtpServerManager.refreshStorageVolumes(this@MainActivity)
            }

            val notificationLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { /* no-op */ }

            val safDriveLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                val uri = result.data?.data
                if (result.resultCode == RESULT_OK && uri != null) {
                    try {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                    } catch (_: Exception) {
                        try {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        } catch (_: Exception) {
                        }
                    }
                    FtpServerManager.refreshStorageVolumes(this@MainActivity)
                    Toast.makeText(
                        this@MainActivity,
                        "External drive unlocked for FTP",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            LaunchedEffect(Unit) {
                // Request notification permission on Android 13+
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                // Check and request storage permissions if needed
                if (!checkHasStoragePermission()) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                        storagePermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_EXTERNAL_STORAGE,
                                Manifest.permission.WRITE_EXTERNAL_STORAGE
                            )
                        )
                    } else if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2 &&
                        ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.READ_EXTERNAL_STORAGE
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        storagePermissionLauncher.launch(
                            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                        )
                    }
                }
            }

            TvFtpTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = TvBackground
                ) {
                    MainTvScreen(
                        serverState = serverState,
                        onStartServer = {
                            if (!checkHasStoragePermission()) {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Storage permission recommended for full file access",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            FtpService.start(this@MainActivity)
                        },
                        onStopServer = {
                            FtpService.stopAndExit(this@MainActivity)
                            finishAndRemoveTask()
                        },
                        onUpdatePort = { newPort ->
                            preferences.port = newPort
                            FtpServerManager.updateConfiguration(
                                port = newPort,
                                startOnBoot = preferences.startOnBoot
                            )
                            if (serverState.status == ServerStatus.RUNNING) {
                                FtpService.stop(this@MainActivity)
                                FtpService.start(this@MainActivity)
                            }
                        },
                        onToggleStartOnBoot = { enabled ->
                            preferences.startOnBoot = enabled
                            FtpServerManager.updateConfiguration(
                                port = preferences.port,
                                startOnBoot = enabled
                            )
                        },
                        onRequestStoragePermission = {
                            requestStoragePermission()
                        },
                        onRefreshStorages = {
                            FtpServerManager.updateStoragePermission(checkHasStoragePermission())
                            FtpServerManager.refreshStorageVolumes(this@MainActivity)
                        },
                        onGrantExternalDrive = { targetPath ->
                            val pickerIntent = StorageUtils.createVolumePickerIntent(
                                context = this@MainActivity,
                                targetPathOrUuid = targetPath
                            )
                            try {
                                safDriveLauncher.launch(pickerIntent)
                            } catch (_: Exception) {
                                try {
                                    val fallbackIntent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                                        addFlags(
                                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                                                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                                        )
                                    }
                                    safDriveLauncher.launch(fallbackIntent)
                                } catch (_: Exception) {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "No system folder picker on this TV. Use ADB commands shown.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        FtpServerManager.updateStoragePermission(checkHasStoragePermission())
        FtpServerManager.refreshStorageVolumes(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(exitReceiver)
        } catch (_: Exception) {
        }
    }

    private fun checkHasStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
                return
            } catch (_: Exception) {
            }

            try {
                val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }

        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
