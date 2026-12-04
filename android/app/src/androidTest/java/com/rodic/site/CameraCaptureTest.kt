package com.rodic.site

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Captures through the selected device camera; the test records the actual device separately. */
@RunWith(AndroidJUnit4::class)
class CameraCaptureTest {
    class Owner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle
            get() = registry
    }

    @Test
    fun cameraXCaptureCanBeRetainedAsEvidence() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals(
            android.content.pm.PackageManager.PERMISSION_GRANTED,
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA),
        )
        val source = captureRawPhoto(context)
        try {
            val spec = retainPhoto(context, source)
            val retained = File(context.filesDir, "evidence/${spec.getString("id")}.jpg")
            assertTrue(retained.length() > 0)
            retained.delete()
        } finally {
            source.delete()
        }
    }
}

fun captureRawPhoto(context: android.content.Context): File {
    ActivityScenario.launch(MainActivity::class.java).use {
        val provider = ProcessCameraProvider.getInstance(context).get(20, TimeUnit.SECONDS)
        val capture = ImageCapture.Builder().build()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var owner: CameraCaptureTest.Owner
        val source = File(context.filesDir, "camera-test-${UUID.randomUUID()}.jpg")
        val completed = CountDownLatch(1)
        val failure = AtomicReference<Exception>()
        try {
            instrumentation.runOnMainSync {
                owner = CameraCaptureTest.Owner()
                owner.registry.currentState = Lifecycle.State.RESUMED
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, capture)
                capture.takePicture(
                    ImageCapture.OutputFileOptions.Builder(source).build(),
                    ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                            completed.countDown()
                        }

                        override fun onError(error: ImageCaptureException) {
                            failure.set(error)
                            completed.countDown()
                        }
                    },
                )
            }
            assertTrue("Camera capture timed out", completed.await(30, TimeUnit.SECONDS))
            assertNull(failure.get())
            return source
        } finally {
            instrumentation.runOnMainSync {
                provider.unbind(capture)
                owner.registry.currentState = Lifecycle.State.DESTROYED
            }
        }
    }
}
