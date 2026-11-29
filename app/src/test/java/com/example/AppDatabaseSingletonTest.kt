package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppDatabaseSingletonTest {

  @Test
  fun getInstance_returnsNonNullSingletonInstance() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val instance1 = AppDatabase.getInstance(context)
    val instance2 = AppDatabase.getInstance(context)

    assertNotNull(instance1)
    assertNotNull(instance2)
    assertSame("getInstance must return the exact same singleton instance", instance1, instance2)
    assertNotNull("gistDao must be accessible", instance1.gistDao())
    assertNotNull("searchHistoryDao must be accessible", instance1.searchHistoryDao())
  }
}
