package com.rodic.site

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoSafetyTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun raw(width: Int = 64, height: Int = 48): File {
        val file = File(context.filesDir, "photo-test-${UUID.randomUUID()}.jpg")
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        image.eraseColor(android.graphics.Color.BLUE)
        file.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        image.recycle()
        return file
    }

    @Test
    fun resizingAndOrientationProduceMatchingEvidence() {
        val source = raw(3000, 1000)
        androidx.exifinterface.media.ExifInterface(source).apply {
            setAttribute(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, "6")
            saveAttributes()
        }
        val spec = retainPhoto(context, source)
        val result = File(context.filesDir, "evidence/${spec.getString("id")}.jpg")
        try {
            val image = BitmapFactory.decodeFile(result.path)
            assertTrue(image.height > image.width)
            assertTrue(image.height <= 2048 && image.width <= 2048)
            image.recycle()
            assertEquals(result.length(), spec.getLong("bytes"))
            val digest =
                java.security.MessageDigest.getInstance("SHA-256").digest(result.readBytes())
            assertEquals(digest.joinToString("") { "%02x".format(it) }, spec.getString("sha256"))
            assertFalse(source.exists())
        } finally {
            result.delete()
            source.delete()
        }
    }

    @Test
    fun lowStorageRejectsNewPhotoWithoutDeletingSavedEvidence() {
        val savedSpec = retainPhoto(context, raw())
        val saved = File(context.filesDir, "evidence/${savedSpec.getString("id")}.jpg")
        val before = saved.readBytes()
        val newPhoto = raw()
        try {
            assertThrows(IllegalStateException::class.java) {
                retainPhoto(context, newPhoto, availableBytes = 1024)
            }
            assertArrayEquals(before, saved.readBytes())
            assertTrue(newPhoto.exists())
        } finally {
            saved.delete()
            newPhoto.delete()
        }
    }

    @Test
    fun interruptedFileInstallationLeavesExistingEvidenceIntact() {
        val savedSpec = retainPhoto(context, raw())
        val saved = File(context.filesDir, "evidence/${savedSpec.getString("id")}.jpg")
        val before = saved.readBytes()
        val directory = saved.parentFile!!
        val initial = directory.list()!!.toSet()
        val next = raw()
        try {
            assertThrows(java.io.IOException::class.java) {
                retainPhoto(
                    context,
                    next,
                    beforeInstall = {
                        throw java.io.IOException("Injected interrupted file installation")
                    },
                )
            }
            assertEquals(initial, directory.list()!!.toSet())
            assertArrayEquals(before, saved.readBytes())
            assertTrue(next.exists())
        } finally {
            saved.delete()
            next.delete()
        }
    }
}
