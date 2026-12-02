# TV FTP Server

A lightweight, D-pad-friendly **Android TV** application written in Kotlin and Jetpack Compose that runs an embedded plain FTP server (`Apache FtpServer`) over your local network (LAN) to transfer files between your PC and Android TV—including **Internal Storage**, **USB flash drives**, and **SD cards**.

---

## Features

- **Passwordless LAN FTP Server:** Plain FTP (no TLS) powered by `org.apache.ftpserver:ftpserver-core:1.2.0` with passwordless (`anonymous`) access.
- **TV Remote & D-Pad UI:** High-contrast 10-foot Jetpack Compose interface with clear focus rings, prominent **Start Server** / **Stop Server** controls, and live activity logs.
- **Multi-Root Storage Sharing:** Shares **Internal Storage** alongside mounted **USB drives** and **SD cards** under `/` (for example `/Internal Storage` and `/USB Storage (...)`).
- **Dual Storage Backend (POSIX + SAF):** Automatically discovers mounted volumes via `StorageManager`, `getExternalFilesDirs`, and `/proc/mounts`, with built-in **Storage Access Framework (SAF)** (`ACTION_OPEN_DOCUMENT_TREE`) support for Android 11–14 TVs that restrict direct `media_rw` access.
- **Large File & Resume Support:** Supports `REST` transfer resume and files larger than `4 GB` using 64-bit random access / `FileChannel` streams.
- **Reliable Connectivity:** Fixed passive port range (`50000–50010`), default configurable port `2121`, and automatic Wi-Fi / Ethernet IP change detection.
- **Background Reliability & Clean Exit:** Runs inside an Android Foreground Service holding a partial `WakeLock` and high-performance `WifiLock`. Clicking **Stop Server** cleanly shuts down the FTP socket, stops the service, and exits the app process.
- **Optional Auto-Start on Boot:** Toggle **Boot: ON/OFF** to launch the FTP server automatically on `BOOT_COMPLETED`.

---

## Requirements & Specs

| Property | Value |
| --- | --- |
| **Application ID** | `com.aistudio.tvftpserver.kxqrvz` |
| **Min SDK** | Android 7.0 (API 24) |
| **Target SDK** | Android 14 (API 34) |
| **Default Port** | `2121` (configurable in UI) |
| **Passive Ports** | `50000–50010` |
| **Authentication** | Passwordless (`anonymous`, no password required) |
| **Leanback Support** | `LEANBACK_LAUNCHER` + TV banner (`res/drawable/banner.png`) |

---

## Building from Source

1. Open the project in **Android Studio** (or use Gradle from the project root).
2. Build the debug APK:
   ```bash
   gradle :app:assembleDebug
   ```
   Output APK: `app/build/outputs/apk/debug/app-debug.apk`
3. Run the unit and Robolectric tests:
   ```bash
   gradle :app:testDebugUnitTest
   ```

---

## Sideloading to Android TV (Wi-Fi ADB)

1. On your Android TV, go to **Settings → Device Preferences → About**, select **Build** 7 times to enable **Developer options**.
2. Open **Developer options** and enable **USB debugging** (and **Network debugging** if available).
3. Find your TV's local IP address under **Settings → Network & Internet**.
4. From your PC (with [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools)):
   ```bash
   adb connect <TV-IP>:5555
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
   *(On newer Android TV 11+ devices using Wireless Debugging pairing codes, run `adb pair <TV-IP>:<PAIR_PORT>` first, then `adb connect <TV-IP>:<CONNECT_PORT>`.)*

---

## Accessing Internal Storage, USB Drives & SD Cards

### Option 1: Directly on the TV (Recommended for USB / SD Drives)
Android 11–14 TVs often mount external drives with `media_rw` restrictions. You can authorize them with your TV remote:
1. Open **TV FTP** and select **Storage Access** at the bottom right.
2. Select **Grant USB / SD Access** and choose **Allow / Use this folder** on your USB drive or SD card.
3. Confirm the drive appears under **SHARED STORAGES**, then press **START SERVER**.

## IMPORTANT: Accessing External Storage such as USB Drives & SD Cards
### Option 2: Via ADB (All Files Access)
For Android TVs without a system file picker UI, grant `MANAGE_EXTERNAL_STORAGE` once via ADB and restart the app:
```bash
adb shell appops set com.aistudio.tvftpserver.kxqrvz MANAGE_EXTERNAL_STORAGE allow
adb shell appops set com.aistudio.tvftpserver.kxqrvz LEGACY_STORAGE allow
adb shell am force-stop com.aistudio.tvftpserver.kxqrvz
```

---

## Connecting from Windows 11

Ensure your PC and TV are on the same LAN/Wi-Fi, then start the server on the TV to view its URL (e.g. `ftp://192.168.1.50:2121`).

- **Windows File Explorer:**
  1. Open File Explorer (`Win + E`), click the address bar, enter `ftp://<TV-IP>:2121`, and press **Enter**.
  2. Choose **Log on anonymously** if prompted.
  3. Open **Internal Storage** or your USB/SD folder inside `/` to browse or transfer files (pasting directly into `/` root is disabled; open a storage volume folder first).
- **FileZilla / WinSCP (recommended for `>4 GB` files & resume):**
  - **Protocol:** FTP (Plain / Insecure)
  - **Host:** `<TV-IP>`
  - **Port:** `2121`
  - **Logon Type:** Anonymous (no username/password needed)
  - **Transfer Mode:** Passive

---

## Project Structure

```text
app/src/main/java/com/example/
├── MainActivity.kt              # Edge-to-edge TV activity, permissions & SAF drive picker
├── model/
│   └── ServerState.kt           # Observable server state, mounted volumes & errors
├── receiver/
│   └── BootReceiver.kt          # Starts FtpService on boot when enabled
├── server/
│   ├── FtpServerManager.kt      # Apache FtpServer lifecycle, listener & Ftplet logging
│   ├── FtpLogManager.kt         # In-memory live console log stream
│   ├── InMemoryUserManager.kt   # Passwordless/anonymous user authentication
│   ├── MultiRootFileSystem.kt   # Virtual root (/) + POSIX storage volumes (REST & >4 GB)
│   └── SafFtpFile.kt            # Storage Access Framework (DocumentsContract) FTP bridge
├── service/
│   └── FtpService.kt            # Foreground service, WakeLock, WifiLock & clean process exit
├── ui/
│   ├── MainTvScreen.kt          # Two-pane TV layout (controls/status + live log)
│   ├── TvTheme.kt               # High-contrast TV color palette & theme
│   ├── components/TvComponents.kt
│   └── dialogs/ConfigDialogs.kt # Port configuration & storage access dialogs
└── util/
    ├── AppPreferences.kt        # Persistent settings (port, start-on-boot)
    ├── NetworkUtils.kt          # LAN IPv4 detection & network observer (Wi-Fi/Ethernet)
    └── StorageUtils.kt          # Volume scanner (StorageManager, /proc/mounts, SAF grants)
```
