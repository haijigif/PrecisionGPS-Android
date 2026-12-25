package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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
    assertTrue("Unexpected appName: $appName", appName == "GPS精度計" || appName == "GPS Precision")
  }

  @Test
  @Config(qualifiers = "ja")
  fun `read Japanese app name`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("GPS精度計", context.getString(R.string.app_name))
  }

  @Test
  @Config(qualifiers = "en")
  fun `read English app name`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("GPS Precision", context.getString(R.string.app_name))
  }
}
