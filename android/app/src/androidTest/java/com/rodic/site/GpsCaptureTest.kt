package com.rodic.site

import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GpsCaptureTest {
    @Test
    fun currentGpsFixHasCoordinatesAccuracyAndCaptureTime() {
        val c = ApplicationProvider.getApplicationContext<android.content.Context>()
        val manager = c.getSystemService(LocationManager::class.java)
        Assume.assumeTrue(
            "Enable GPS on the physical phone to verify satellite positioning",
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER),
        )
        ActivityScenario.launch(MainActivity::class.java).use {
            val signal = CancellationSignal()
            val done = CountDownLatch(1)
            val location = AtomicReference<Location>()
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager,
                    LocationManager.GPS_PROVIDER,
                    signal,
                    ContextCompat.getMainExecutor(c),
                ) {
                    location.set(it)
                    done.countDown()
                }
                Assume.assumeTrue(
                    "No GPS fix within 45 seconds; physical outdoor check required",
                    done.await(45, TimeUnit.SECONDS),
                )
                Assume.assumeNotNull(location.get())
                val fix = location.get()
                assertTrue(fix.latitude in -90.0..90.0 && fix.longitude in -180.0..180.0)
                assertTrue(fix.hasAccuracy() && fix.accuracy >= 0)
                assertTrue(fix.time > 0)
                InstrumentationRegistry.getInstrumentation()
                    .sendStatus(
                        0,
                        android.os.Bundle().apply {
                            putString(
                                "stream",
                                "GPS fix obtained; accuracy ${fix.accuracy} metres. Coordinates deliberately omitted from test logs.\n",
                            )
                        },
                    )
            } finally {
                signal.cancel()
            }
        }
    }
}
