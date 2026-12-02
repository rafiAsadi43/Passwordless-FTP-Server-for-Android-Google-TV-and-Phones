package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.ServerState
import com.example.model.ServerStatus
import com.example.util.AppPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("TV FTP", appName)
  }

  @Test
  fun `preferences default values`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = AppPreferences(context)
    assertEquals(2121, prefs.port)
    assertEquals("tv", prefs.username)
    assertNotNull(prefs.password)
    assertTrue(prefs.password.isNotEmpty())
  }

  @Test
  fun `server state ftp url formatting`() {
    val state = ServerState(
      status = ServerStatus.RUNNING,
      ipAddress = "192.168.1.150",
      port = 2121
    )
    assertEquals("ftp://192.168.1.150:2121", state.ftpUrl)
  }
}
