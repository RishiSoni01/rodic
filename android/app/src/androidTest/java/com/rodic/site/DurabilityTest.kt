package com.rodic.site

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DurabilityTest {
    @Test
    fun queueAndPhotosSurviveDatabaseReopen(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "test-${UUID.randomUUID()}.db"
        val photo =
            java.io.File(context.filesDir, "test-${UUID.randomUUID()}.jpg").apply {
                writeBytes(byteArrayOf(1, 2, 3))
            }
        val payload = "{\"id\":\"stable-id\",\"photoPath\":\"${photo.path}\"}"
        var db = Room.databaseBuilder(context, Database::class.java, name).build()
        db.store().draft(Draft("engineer", "rfi", payload))
        db.store().save(Job("stable-id", "engineer", payload), "rfi")
        db.store().draft(Draft("engineer", "rfi", payload))
        assertNull(db.store().draft("engineer", "rfi"))
        db.close()
        db = Room.databaseBuilder(context, Database::class.java, name).build()
        val jobs = db.store().pending("engineer")
        assertEquals(1, jobs.size)
        assertEquals("stable-id", jobs.single().id)
        assertEquals(payload, jobs.single().payload)
        assertArrayEquals(byteArrayOf(1, 2, 3), photo.readBytes())
        try {
            db.store().enqueue(Job("stable-id", "engineer", payload))
            fail("Duplicate local ID must fail")
        } catch (_: android.database.sqlite.SQLiteConstraintException) {}
        assertTrue(db.store().pending("engineer2").isEmpty())
        db.store().progress("stable-id", "PENDING", "Two photos uploaded", 2)
        db.store().progress("stable-id", "PENDING", "Retrying connection", 0)
        assertEquals(2, db.store().jobs("engineer").first().single().uploaded)
        db.store().progress("stable-id", "ACCEPTED", "Accepted", 3)
        db.store().progress("stable-id", "PENDING", "Late retry failed", 0)
        assertEquals("ACCEPTED", db.store().jobs("engineer").first().single().state)
        db.close()
        context.deleteDatabase(name)
        photo.delete()
    }
}
