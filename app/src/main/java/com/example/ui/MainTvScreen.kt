package com.example.ui

import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ServerState
import com.example.model.ServerStatus
import com.example.server.FtpLogManager
import com.example.ui.components.TvFocusableButton
import com.example.ui.components.TvHeroActionButton
import com.example.ui.components.TvNetworkBadge
import com.example.ui.components.TvStatusBadge
import com.example.ui.dialogs.PortDialog
import com.example.ui.dialogs.StoragePermissionDialog
import com.example.util.StorageUtils
import java.io.File
import java.util.Locale

@Composable
fun MainTvScreen(
    serverState: ServerState,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onUpdatePort: (Int) -> Unit,
    onToggleStartOnBoot: (Boolean) -> Unit,
    onRequestStoragePermission: () -> Unit,
    onRefreshStorages: () -> Unit = {},
    onGrantExternalDrive: (String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val logs by FtpLogManager.logs.collectAsState()
    val logListState = rememberLazyListState()
    val leftPaneScrollState = rememberScrollState()

    var showPortDialog by remember { mutableStateOf(false) }
    var showPermissionDialog by remember { mutableStateOf(false) }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            logListState.animateScrollToItem(logs.size - 1)
        }
    }

    val isRunning = serverState.status == ServerStatus.RUNNING
    val isStarting = serverState.status == ServerStatus.STARTING

    val (freeSpaceStr, totalSpaceStr) = remember(serverState.status) {
        getStorageStats()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TvBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(TvFocusRing.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                            .border(1.dp, TvFocusRing, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "FTP",
                            color = TvFocusRing,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "TV FTP SERVER",
                        color = TvTextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    TvStatusBadge(status = serverState.status)

                    if (isRunning && serverState.activeConnections > 0) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "${serverState.activeConnections} active client${if (serverState.activeConnections > 1) "s" else ""}",
                            color = TvGreen,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                TvNetworkBadge(
                    ipAddress = serverState.ipAddress,
                    isEthernet = serverState.isEthernet
                )
            }

            // Main Two-Pane Split Content
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // LEFT PANE: Server Details & Controls
                Column(
                    modifier = Modifier
                        .weight(1.18f)
                        .fillMaxHeight()
                        .verticalScroll(leftPaneScrollState),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // PROMINENT HERO ACTION BUTTONS: START & STOP (TOP PRIORITY)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TvHeroActionButton(
                            title = if (isStarting) "STARTING..." else "START SERVER",
                            subtitle = if (isRunning) "Server is active" else "Launch FTP on TV",
                            icon = Icons.Default.PlayArrow,
                            onClick = onStartServer,
                            isActive = !isRunning && !isStarting,
                            activeColor = TvGreen,
                            modifier = Modifier.weight(1f),
                            testTag = "start_server_button"
                        )

                        TvHeroActionButton(
                            title = "STOP SERVER",
                            subtitle = if (isRunning) "Stop & exit app" else "Exit application",
                            icon = Icons.Default.Stop,
                            onClick = onStopServer,
                            isActive = true,
                            activeColor = TvRed,
                            modifier = Modifier.weight(1f),
                            testTag = "stop_server_button"
                        )
                    }

                    // Connection Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(TvSurface, RoundedCornerShape(14.dp))
                            .border(
                                1.5.dp,
                                if (isRunning) TvGreen.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.08f),
                                RoundedCornerShape(14.dp)
                            )
                            .padding(14.dp)
                    ) {
                        Text(
                            text = "FTP CONNECTION URL (PASSWORDLESS)",
                            color = TvTextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = serverState.ftpUrl,
                            color = if (isRunning) TvFocusRing else TvTextSecondary,
                            fontSize = 22.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("ftp_url_display")
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Access Info Grid (Passwordless, Port)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Passwordless Access Badge
                            Column(
                                modifier = Modifier
                                    .weight(1.15f)
                                    .background(TvSurfaceElevated, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "ACCESS",
                                        color = TvTextSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Icon(
                                        imageVector = Icons.Default.LockOpen,
                                        contentDescription = null,
                                        tint = TvGreen,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Passwordless",
                                    color = TvGreen,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "No user ID / password",
                                    color = TvTextSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Port & Passive Range
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(TvSurfaceElevated, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "PORT / PASSIVE",
                                    color = TvTextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${serverState.port} / 50000-10",
                                    color = TvTextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Passive mode ready",
                                    color = TvTextSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Shared Storage Volumes (Internal + USB / SD Cards)
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(TvConsoleBg, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("shared_storages_box")
                        ) {
                            if (serverState.storageVolumes.isEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = TvFocusRing,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Root: ${serverState.rootDirectory}  |  Free: $freeSpaceStr / $totalSpaceStr",
                                        color = TvTextSecondary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            } else {
                                Text(
                                    text = "SHARED STORAGES (${serverState.storageVolumes.size})",
                                    color = TvTextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp
                                )
                                serverState.storageVolumes.take(3).forEach { vol ->
                                    val volFree = StorageUtils.formatBytes(vol.availableBytes)
                                    val volTotal = StorageUtils.formatBytes(vol.totalBytes)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = if (vol.isRemovable) Icons.Default.Usb else Icons.Default.Folder,
                                                contentDescription = null,
                                                tint = if (vol.isRemovable) TvGreen else TvFocusRing,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "/${vol.ftpName}",
                                                color = TvTextPrimary,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "$volFree free / $volTotal",
                                            color = TvTextSecondary,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                                if (serverState.storageVolumes.size > 3) {
                                    Text(
                                        text = "+${serverState.storageVolumes.size - 3} more external volume(s) shared under /",
                                        color = TvGreen,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                if (serverState.blockedStoragePaths.isNotEmpty()) {
                                    val permLabel = if (serverState.hasStoragePermission) "AllFiles=ON" else "AllFiles=OFF"
                                    Text(
                                        text = "Blocked ($permLabel): ${serverState.blockedStoragePaths.joinToString(", ")}",
                                        color = TvAmber,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Error Banner if present
                        if (serverState.errorMessage != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(TvRed.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                                    .border(1.dp, TvRed.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .padding(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = TvRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = serverState.errorMessage,
                                    color = TvRed,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    // Configuration Actions & Helpers
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TvFocusableButton(
                            text = "Port: ${serverState.port}",
                            icon = Icons.Default.SettingsEthernet,
                            onClick = { showPortDialog = true },
                            modifier = Modifier.weight(0.95f),
                            testTag = "change_port_button"
                        )
                        TvFocusableButton(
                            text = if (serverState.startOnBoot) "Boot: ON" else "Boot: OFF",
                            icon = Icons.Default.PowerSettingsNew,
                            onClick = { onToggleStartOnBoot(!serverState.startOnBoot) },
                            modifier = Modifier.weight(0.95f),
                            isPrimaryAction = serverState.startOnBoot,
                            primaryColor = TvFocusRing,
                            testTag = "toggle_boot_button"
                        )
                        TvFocusableButton(
                            text = if (serverState.hasStoragePermission && serverState.blockedStoragePaths.isEmpty()) "Storage: OK" else "Storage Access",
                            icon = Icons.Default.Security,
                            onClick = {
                                onRefreshStorages()
                                showPermissionDialog = true
                            },
                            modifier = Modifier.weight(1.1f),
                            isPrimaryAction = !serverState.hasStoragePermission || serverState.blockedStoragePaths.isNotEmpty(),
                            primaryColor = TvAmber,
                            testTag = "storage_permission_button"
                        )
                    }
                }

                // RIGHT PANE: Live Console Log
                Column(
                    modifier = Modifier
                        .weight(0.88f)
                        .fillMaxHeight()
                        .background(TvConsoleBg, RoundedCornerShape(14.dp))
                        .border(1.dp, TvConsoleBorder, RoundedCornerShape(14.dp))
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(if (isRunning) TvGreen else TvTextSecondary, RoundedCornerShape(4.dp))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "LIVE ACTIVITY LOG",
                                color = TvTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        }

                        TvFocusableButton(
                            text = "Clear",
                            icon = Icons.Default.DeleteSweep,
                            onClick = { FtpLogManager.clear() },
                            testTag = "clear_log_button"
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        if (logs.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Ready to connect",
                                    color = TvTextSecondary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Connect directly with FileZilla, Cyberduck, or Windows Explorer over LAN. No password required.",
                                    color = TvTextSecondary.copy(alpha = 0.7f),
                                    fontSize = 12.sp,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        } else {
                            LazyColumn(
                                state = logListState,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(logs) { logEntry ->
                                    val logColor = when {
                                        logEntry.contains("error", ignoreCase = true) || logEntry.contains("failed", ignoreCase = true) -> TvRed
                                        logEntry.contains("started", ignoreCase = true) || logEntry.contains("complete", ignoreCase = true) || logEntry.contains("authenticated", ignoreCase = true) -> TvGreen
                                        logEntry.contains("connected", ignoreCase = true) || logEntry.contains("download", ignoreCase = true) || logEntry.contains("upload", ignoreCase = true) -> TvFocusRing
                                        else -> TvTextSecondary
                                    }

                                    Text(
                                        text = logEntry,
                                        color = logColor,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Dialogs
        if (showPortDialog) {
            PortDialog(
                currentPort = serverState.port,
                onDismiss = { showPortDialog = false },
                onSave = { newPort ->
                    showPortDialog = false
                    onUpdatePort(newPort)
                }
            )
        }

        if (showPermissionDialog) {
            StoragePermissionDialog(
                hasPermission = serverState.hasStoragePermission,
                blockedPaths = serverState.blockedStoragePaths,
                onGrantExternalDrive = onGrantExternalDrive,
                onRescan = onRefreshStorages,
                onDismiss = {
                    onRefreshStorages()
                    showPermissionDialog = false
                }
            )
        }
    }
}

private fun getStorageStats(): Pair<String, String> {
    return try {
        val root = Environment.getExternalStorageDirectory() ?: File("/sdcard")
        val stat = StatFs(root.path)
        val freeBytes = stat.availableBlocksLong * stat.blockSizeLong
        val totalBytes = stat.blockCountLong * stat.blockSizeLong
        val freeGb = String.format(Locale.US, "%.1f GB", freeBytes / (1024.0 * 1024.0 * 1024.0))
        val totalGb = String.format(Locale.US, "%.1f GB", totalBytes / (1024.0 * 1024.0 * 1024.0))
        Pair(freeGb, totalGb)
    } catch (_: Exception) {
        Pair("--", "--")
    }
}
