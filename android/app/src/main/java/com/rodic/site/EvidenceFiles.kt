package com.rodic.site

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import org.json.JSONObject

/** The injection point exercises an interrupted installation without exhausting the device disk. */
fun retainPhoto(
    c: Context,
    raw: File,
    availableBytes: Long = android.os.StatFs(c.filesDir.path).availableBytes,
    beforeInstall: () -> Unit = {},
): JSONObject {
    check(availableBytes > 10L * 1024 * 1024) {
        "Not enough storage for a new photo. Existing evidence is safe."
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(raw.path, bounds)
    check(bounds.outWidth > 0 && bounds.outHeight > 0) { "Invalid camera image" }
    var sample = 1
    while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
    val bitmap =
        BitmapFactory.decodeFile(raw.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("Invalid camera image")
    var rotated: Bitmap? = null
    val id = UUID.randomUUID().toString()
    val dir = File(c.filesDir, "evidence").apply { mkdirs() }
    val temp = File(dir, "$id.tmp")
    try {
        val exif = androidx.exifinterface.media.ExifInterface(raw)
        val matrix =
            android.graphics.Matrix().apply {
                postRotate(exif.rotationDegrees.toFloat())
                if (exif.isFlipped) postScale(-1f, 1f)
            }
        rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        FileOutputStream(temp).use {
            check(rotated.compress(Bitmap.CompressFormat.JPEG, 80, it))
            it.fd.sync()
        }
        beforeInstall()
        val target = File(dir, "$id.jpg")
        check(temp.renameTo(target)) { "Photo could not be saved. Retry capture." }
        val descriptor =
            android.system.Os.open(
                dir.path,
                android.system.OsConstants.O_RDONLY,
                0,
            )
        try {
            android.system.Os.fsync(descriptor)
        } finally {
            android.system.Os.close(descriptor)
        }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        target.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        raw.delete()
        return JSONObject()
            .put("id", id)
            .put("bytes", target.length())
            .put("sha256", digest.digest().joinToString("") { "%02x".format(it) })
    } finally {
        temp.delete()
        if (rotated !== bitmap) rotated?.recycle()
        bitmap.recycle()
    }
}
