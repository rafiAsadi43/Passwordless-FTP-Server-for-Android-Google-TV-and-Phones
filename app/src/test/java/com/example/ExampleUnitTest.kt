package com.example

import com.example.server.FtpServerManager
import com.example.util.StorageVolumeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.Socket

class ExampleUnitTest {

  @Test
  fun testFtpServerStartAndConnectMultiRoot() {
    val baseTemp = File("/tmp/ftp_test_multiroot").apply {
      deleteRecursively()
      mkdirs()
    }
    val internalDir = File(baseTemp, "internal").apply { mkdirs() }
    val usbDir = File(baseTemp, "usb_drive").apply { mkdirs() }
    val sdDir = File(baseTemp, "sd_card").apply { mkdirs() }

    File(internalDir, "movie.mkv").writeText("internal_video_data")
    File(usbDir, "pen_drive_file.txt").writeText("hello_from_usb")

    val volumes = listOf(
      StorageVolumeInfo("Internal Storage", internalDir, "Internal Storage", false, 1000L, 500L),
      StorageVolumeInfo("SanDisk USB (1234-5678)", usbDir, "SanDisk USB", true, 2000L, 1000L),
      StorageVolumeInfo("SD Card (ABCD-9999)", sdDir, "SD Card", true, 3000L, 1500L)
    )

    val result = FtpServerManager.start(
      port = 2125,
      passivePortRange = "50000-50010",
      volumesProvider = { volumes }
    )
    assertTrue("Server should start: ${result.exceptionOrNull()?.message}", result.isSuccess)

    try {
      val socket = Socket("127.0.0.1", 2125)
      val reader = socket.getInputStream().bufferedReader()
      val writer = socket.getOutputStream().bufferedWriter()

      val welcome = reader.readLine()
      assertTrue(welcome.startsWith("220"))

      // Passwordless login
      writer.write("USER anonymous\r\n")
      writer.flush()
      assertTrue(reader.readLine().startsWith("331"))

      writer.write("PASS \r\n")
      writer.flush()
      assertTrue(reader.readLine().startsWith("230"))

      // PWD should be /
      writer.write("PWD\r\n")
      writer.flush()
      val pwdReply = reader.readLine()
      assertTrue("Expected root PWD: $pwdReply", pwdReply.contains("\"/\""))

      // LIST at / via PASV should include all 3 storage volumes
      writer.write("PASV\r\n")
      writer.flush()
      val pasvReply = reader.readLine()
      assertTrue("Expected PASV 227: $pasvReply", pasvReply.startsWith("227"))
      val pasvPort = parsePasvPort(pasvReply)

      val dataSocket = Socket("127.0.0.1", pasvPort)
      writer.write("LIST\r\n")
      writer.flush()
      assertTrue(reader.readLine().startsWith("150"))
      val listing = dataSocket.getInputStream().bufferedReader().readText()
      dataSocket.close()
      assertTrue(reader.readLine().startsWith("226"))

      assertTrue("Listing missing Internal Storage: $listing", listing.contains("Internal Storage"))
      assertTrue("Listing missing USB drive: $listing", listing.contains("SanDisk USB (1234-5678)"))
      assertTrue("Listing missing SD Card: $listing", listing.contains("SD Card (ABCD-9999)"))

      // CWD into USB drive and create a directory + upload file
      writer.write("CWD /SanDisk USB (1234-5678)\r\n")
      writer.flush()
      assertTrue(reader.readLine().startsWith("250"))

      writer.write("MKD Backups\r\n")
      writer.flush()
      assertTrue(reader.readLine().startsWith("257"))
      assertTrue(File(usbDir, "Backups").isDirectory)

      // Upload a file into USB drive
      writer.write("PASV\r\n")
      writer.flush()
      val uploadPasvPort = parsePasvPort(reader.readLine())
      val uploadSocket = Socket("127.0.0.1", uploadPasvPort)
      writer.write("STOR uploaded.txt\r\n")
      writer.flush()
      assertTrue(reader.readLine().startsWith("150"))
      uploadSocket.getOutputStream().use { it.write("0123456789ABCDEF".toByteArray()) }
      assertTrue(reader.readLine().startsWith("226"))
      assertEquals("0123456789ABCDEF", File(usbDir, "uploaded.txt").readText())

      // Download with REST offset (resume from byte 10)
      writer.write("PASV\r\n")
      writer.flush()
      val dlPasvPort = parsePasvPort(reader.readLine())
      val dlSocket = Socket("127.0.0.1", dlPasvPort)

      writer.write("REST 10\r\n")
      writer.flush()
      assertTrue(reader.readLine().startsWith("350"))

      writer.write("RETR uploaded.txt\r\n")
      writer.flush()
      assertTrue(reader.readLine().startsWith("150"))
      val resumedData = dlSocket.getInputStream().bufferedReader().readText()
      dlSocket.close()
      assertTrue(reader.readLine().startsWith("226"))
      assertEquals("ABCDEF", resumedData)

      // Protect volume root from deletion
      writer.write("RMD /SanDisk USB (1234-5678)\r\n")
      writer.flush()
      val rmdReply = reader.readLine()
      assertTrue("Expected error deleting volume root, got: $rmdReply", rmdReply.startsWith("4") || rmdReply.startsWith("5"))
      assertTrue(usbDir.exists())

      // CDUP returns to /
      writer.write("CDUP\r\n")
      writer.flush()
      assertTrue(reader.readLine().startsWith("250"))
      writer.write("PWD\r\n")
      writer.flush()
      assertTrue(reader.readLine().contains("\"/\""))

      socket.close()
    } finally {
      FtpServerManager.stop()
      val logs = com.example.server.FtpLogManager.logs.value
      logs.forEach { println("LOG: $it") }
      assertTrue("Unexpected stop error in logs: $logs", logs.none { it.contains("Error stopping server") })
      baseTemp.deleteRecursively()
    }
  }

  @Test
  fun testFtpServerCleanRestartAfterStop() {
    val tempDir = File("/tmp/ftp_test_restart").apply {
      deleteRecursively()
      mkdirs()
    }
    try {
      val r1 = FtpServerManager.start(port = 2126, customRootDir = tempDir)
      assertTrue(r1.isSuccess)
      assertTrue(FtpServerManager.isRunning())

      FtpServerManager.stop()
      assertEquals(com.example.model.ServerStatus.STOPPED, FtpServerManager.serverState.value.status)
      assertTrue(!FtpServerManager.isRunning())

      val logsAfterStop = com.example.server.FtpLogManager.logs.value
      assertTrue("Unexpected stop error: $logsAfterStop", logsAfterStop.none { it.contains("Error stopping server") })

      val r2 = FtpServerManager.start(port = 2126, customRootDir = tempDir)
      assertTrue("Server should restart cleanly on same port", r2.isSuccess)
      assertTrue(FtpServerManager.isRunning())
      FtpServerManager.stop()
    } finally {
      FtpServerManager.stop()
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun testParseProcMountsForExternalStorages() {
    val sampleMounts = listOf(
      "/dev/block/dm-0 / ext4 ro 0 0",
      "/dev/fuse /storage/emulated fuse rw 0 0",
      "/dev/fuse /storage/self tmpfs ro 0 0",
      "/dev/fuse /storage/1234-5678 fuse rw 0 0",
      "/dev/block/vold/public:8,1 /mnt/media_rw/1234-5678 exfat rw 0 0",
      "/dev/block/sda1 /mnt/usb_storage/USB_DISK0/udisk0 vfat rw 0 0",
      "/dev/fuse /mnt/pass_through/0/1234-5678 fuse rw 0 0"
    )
    val parsed = com.example.util.StorageUtils.parseMountLines(sampleMounts.asSequence())
    assertEquals(
      listOf(
        "/storage/1234-5678",
        "/mnt/media_rw/1234-5678",
        "/mnt/usb_storage/USB_DISK0/udisk0"
      ),
      parsed
    )
  }

  private fun parsePasvPort(pasvLine: String): Int {
    val start = pasvLine.indexOf('(')
    val end = pasvLine.indexOf(')')
    val parts = pasvLine.substring(start + 1, end).split(',').map { it.trim().toInt() }
    return parts[4] * 256 + parts[5]
  }
}
