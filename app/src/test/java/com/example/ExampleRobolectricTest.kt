package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.DiagnosticsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
    fun `read app_name string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("206 OBD Studio", appName)
    }

    @Test
    fun `seeds default Peugeot 206 profile and disabled alert rules in Room`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.getInstance(context)
        val repo = DiagnosticsRepository(db)
        repo.ensureDefaultsSeeded()

        val vehicles = repo.vehicleProfiles.first()
        assertTrue(vehicles.isNotEmpty())
        val defaultCar = vehicles.first()
        assertEquals("Peugeot", defaultCar.make)
        assertEquals("206", defaultCar.model)
        assertEquals(false, defaultCar.ecuConfirmed)

        val rules = repo.alertRules.first()
        assertTrue(rules.all { !it.enabled })
    }
}
