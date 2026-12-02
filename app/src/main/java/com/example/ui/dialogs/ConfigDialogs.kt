package com.example.ui.dialogs

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.TvConsoleBg
import com.example.ui.TvFocusRing
import com.example.ui.TvGreen
import com.example.ui.TvRed
import com.example.ui.TvSurface
import com.example.ui.TvSurfaceElevated
import com.example.ui.TvTextPrimary
import com.example.ui.TvTextSecondary
import com.example.ui.components.TvFocusableButton
import com.example.util.AppPreferences

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortDialog(
    currentPort: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    var portText by remember { mutableStateOf(currentPort.toString()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(480.dp)
                .background(TvSurface, RoundedCornerShape(16.dp))
                .border(1.5.dp, TvFocusRing.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            Text(
                text = "Change FTP Port",
                color = TvTextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Default is 2121. Non-root apps must use ports > 1024.",
                color = TvTextSecondary,
                fontSize = 14.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Quick pick ports
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(2121, 8021, 55555).forEach { p ->
                    TvFocusableButton(
                        text = "$p",
                        onClick = { portText = p.toString() },
                        modifier = Modifier.weight(1f),
                        isPrimaryAction = portText == p.toString()
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = portText,
                onValueChange = {
                    portText = it
                    errorMessage = null
                },
                label = { Text("Port Number") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TvTextPrimary,
                    unfocusedTextColor = TvTextPrimary,
                    focusedBorderColor = TvFocusRing,
                    unfocusedBorderColor = TvSurfaceElevated,
                    focusedLabelColor = TvFocusRing,
                    unfocusedLabelColor = TvTextSecondary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = errorMessage ?: "",
                    color = TvRed,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TvFocusableButton(
                    text = "Cancel",
                    icon = Icons.Default.Close,
                    onClick = onDismiss,
                    modifier = Modifier.padding(end = 8.dp)
                )
                TvFocusableButton(
                    text = "Save",
                    icon = Icons.Default.Check,
                    isPrimaryAction = true,
                    onClick = {
                        val parsed = portText.toIntOrNull()
                        if (parsed == null || parsed < 1 || parsed > 65535) {
                            errorMessage = "Please enter a valid port between 1 and 65535"
                        } else {
                            onSave(parsed)
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasswordDialog(
    currentPassword: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var passwordText by remember { mutableStateOf(currentPassword) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(480.dp)
                .background(TvSurface, RoundedCornerShape(16.dp))
                .border(1.5.dp, TvFocusRing.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            Text(
                text = "Change FTP Password",
                color = TvTextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Anonymous access is disabled. Use a secure password.",
                color = TvTextSecondary,
                fontSize = 14.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = passwordText,
                onValueChange = {
                    passwordText = it
                    errorMessage = null
                },
                label = { Text("Password") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TvTextPrimary,
                    unfocusedTextColor = TvTextPrimary,
                    focusedBorderColor = TvFocusRing,
                    unfocusedBorderColor = TvSurfaceElevated,
                    focusedLabelColor = TvFocusRing,
                    unfocusedLabelColor = TvTextSecondary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            TvFocusableButton(
                text = "Generate Random Password",
                icon = Icons.Default.AutoMode,
                onClick = {
                    passwordText = AppPreferences.generateRandomPassword()
                },
                modifier = Modifier.fillMaxWidth()
            )

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = errorMessage ?: "",
                    color = TvRed,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TvFocusableButton(
                    text = "Cancel",
                    icon = Icons.Default.Close,
                    onClick = onDismiss,
                    modifier = Modifier.padding(end = 8.dp)
                )
                TvFocusableButton(
                    text = "Save",
                    icon = Icons.Default.Check,
                    isPrimaryAction = true,
                    onClick = {
                        val trimmed = passwordText.trim()
                        if (trimmed.isEmpty()) {
                            errorMessage = "Password cannot be empty"
                        } else {
                            onSave(trimmed)
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsernameDialog(
    currentUsername: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var userText by remember { mutableStateOf(currentUsername) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(480.dp)
                .background(TvSurface, RoundedCornerShape(16.dp))
                .border(1.5.dp, TvFocusRing.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            Text(
                text = "Change FTP Username",
                color = TvTextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Default is 'tv'.",
                color = TvTextSecondary,
                fontSize = 14.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = userText,
                onValueChange = {
                    userText = it
                    errorMessage = null
                },
                label = { Text("Username") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TvTextPrimary,
                    unfocusedTextColor = TvTextPrimary,
                    focusedBorderColor = TvFocusRing,
                    unfocusedBorderColor = TvSurfaceElevated,
                    focusedLabelColor = TvFocusRing,
                    unfocusedLabelColor = TvTextSecondary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = errorMessage ?: "",
                    color = TvRed,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TvFocusableButton(
                    text = "Cancel",
                    icon = Icons.Default.Close,
                    onClick = onDismiss,
                    modifier = Modifier.padding(end = 8.dp)
                )
                TvFocusableButton(
                    text = "Save",
                    icon = Icons.Default.Check,
                    isPrimaryAction = true,
                    onClick = {
                        val trimmed = userText.trim()
                        if (trimmed.isEmpty()) {
                            errorMessage = "Username cannot be empty"
                        } else {
                            onSave(trimmed)
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoragePermissionDialog(
    hasPermission: Boolean,
    blockedPaths: List<String> = emptyList(),
    onGrantExternalDrive: (String?) -> Unit = {},
    onRescan: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val pkgName = context.packageName

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(620.dp)
                .background(TvSurface, RoundedCornerShape(16.dp))
                .border(1.5.dp, TvFocusRing.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.FolderShared,
                    contentDescription = null,
                    tint = if (hasPermission && blockedPaths.isEmpty()) TvGreen else TvRed,
                    modifier = Modifier.padding(end = 12.dp)
                )
                Text(
                    text = if (hasPermission) "Storage Access: Granted" else "Storage Access: Required",
                    color = TvTextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = if (hasPermission) {
                    "All Files Access is GRANTED, but if a drive is still blocked, grant legacy storage and force-stop/reopen:"
                } else {
                    "All Files Access is DENIED. Run these ADB commands, then reopen the app:"
                },
                color = TvTextSecondary,
                fontSize = 13.sp
            )

            if (blockedPaths.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Blocked path(s): ${blockedPaths.joinToString()}",
                    color = TvRed,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "ADB Terminal Commands:",
                color = TvTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TvConsoleBg, RoundedCornerShape(8.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Terminal,
                        contentDescription = null,
                        tint = TvFocusRing,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        text = "adb shell appops set $pkgName MANAGE_EXTERNAL_STORAGE allow",
                        color = TvGreen,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "adb shell appops set $pkgName LEGACY_STORAGE allow",
                    color = TvGreen,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "adb shell am force-stop $pkgName",
                    color = TvFocusRing,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            TvFocusableButton(
                text = if (blockedPaths.isNotEmpty()) {
                    "Grant USB / SD Access (${blockedPaths.first().substringAfterLast('/')})"
                } else {
                    "Add USB / SD Folder Access"
                },
                icon = Icons.Default.Usb,
                isPrimaryAction = true,
                primaryColor = TvGreen,
                onClick = { onGrantExternalDrive(blockedPaths.firstOrNull()) },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                TvFocusableButton(
                    text = "Settings",
                    icon = Icons.AutoMirrored.Filled.Launch,
                    onClick = { tryOpenSettings(context, pkgName) },
                    modifier = Modifier.weight(1f)
                )

                TvFocusableButton(
                    text = "Rescan Drives",
                    icon = Icons.Default.AutoMode,
                    onClick = onRescan,
                    modifier = Modifier.weight(1f)
                )

                TvFocusableButton(
                    text = "Done",
                    icon = Icons.Default.Check,
                    isPrimaryAction = blockedPaths.isEmpty(),
                    onClick = onDismiss,
                    modifier = Modifier.weight(0.8f)
                )
            }
        }
    }
}

private fun tryOpenSettings(context: Context, packageName: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            return
        } catch (_: Exception) {
        }

        try {
            val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            return
        } catch (_: Exception) {
        }
    }

    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}
