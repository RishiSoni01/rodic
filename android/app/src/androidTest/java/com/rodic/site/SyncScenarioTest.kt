package com.rodic.site

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Three invocations let the host reboot the emulator between durable save and verification. Images
 * are explicitly synthetic fixtures; this does not verify physical camera capture.
 */
@RunWith(AndroidJUnit4::class)
class SyncScenarioTest {
    @Test
    fun scenario(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        InstrumentationRegistry.getArguments().getString("apiOrigin")?.let { origin ->
            ConnectionConfig.save(context, origin)
        }
        val prefs = context.getSharedPreferences("scenario", 0)
        val store = Database.get(context).store()
        fun api(user: String) =
            Api(android.util.Base64.encodeToString("$user:RodicDemo!2026".toByteArray(), 2))
        when (InstrumentationRegistry.getArguments().getString("phase")) {
            "prepare" -> {
                val r =
                    JSONObject(
                        api("contractor")
                            .request(
                                "/rfis",
                                "POST",
                                JSONObject()
                                    .put(
                                        "packageName",
                                        InstrumentationRegistry.getArguments()
                                            .getString("deviceLabel") ?: "Emulator acceptance",
                                    )
                                    .put("chainageFrom", 12300)
                                    .put("chainageTo", 12550)
                                    .put("layer", "WMM")
                                    .put("description", "Synthetic three-photo recovery test")
                                    .put("revision", 0)
                                    .toString(),
                            )
                    )
                val id = r.getString("id")
                api("contractor").request("/rfis/$id/submit", "POST", "{}")
                val assigned = api("admin").request("/rfis/$id/assign", "POST", "[\"engineer\"]")
                store.requests(listOf(CachedRfi("engineer", id, assigned)))
                prefs.edit().putString("rfi", assigned).commit()
                Vault(context).set("engineer", "RodicDemo!2026")
            }
            "stage" -> {
                val r = JSONObject(prefs.getString("rfi", null)!!)
                val photos = JSONArray()
                repeat(3) { n ->
                    if (
                        InstrumentationRegistry.getArguments().getString("cameraPhotos") == "true"
                    ) {
                        photos.put(retainPhoto(context, captureRawPhoto(context)))
                        return@repeat
                    }
                    val raw = File(context.filesDir, "synthetic-${UUID.randomUUID()}.jpg")
                    val bitmap = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(
                        listOf(
                            android.graphics.Color.RED,
                            android.graphics.Color.GREEN,
                            android.graphics.Color.BLUE,
                        )[n]
                    )
                    raw.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                    bitmap.recycle()
                    photos.put(retainPhoto(context, raw))
                }
                val id = UUID.randomUUID().toString()
                val manifest =
                    JSONObject()
                        .put("id", id)
                        .put("rfiId", r.getString("id"))
                        .put("revision", r.getInt("revision"))
                        .put("round", r.getInt("round"))
                        .put("assignmentVersion", r.getInt("assignment_version"))
                        .put("deviceTime", Instant.now().toString())
                        .put("timezone", "Asia/Kolkata")
                        .put("decision", "Approved")
                        .put("notes", "Synthetic emulator evidence")
                        .put("reason", "")
                        .put("gpsReason", "Automated synthetic fixture; no real GPS measurement")
                        .put("photos", photos)
                store.save(Job(id, "engineer", manifest.toString()), r.getString("id"))
                prefs.edit().putString("inspection", id).commit()
                InstrumentationRegistry.getInstrumentation()
                    .sendStatus(
                        0,
                        android.os.Bundle().apply { putString("stream", "INSPECTION_ID=$id\n") },
                    )
                SyncWorker.schedule(context)
                assertEquals(1, store.pending("engineer").count { it.id == id })
            }
            "verify" -> {
                val id = prefs.getString("inspection", null)!!
                SyncWorker.schedule(context)
                var result: JSONObject? = null
                for (n in 0 until 180) {
                    result =
                        runCatching { JSONObject(api("engineer").request("/inspections/$id")) }
                            .getOrNull()
                    if (result?.optString("outcome") == "ACCEPTED") break
                    Thread.sleep(1000)
                }
                assertEquals("ACCEPTED", result?.optString("outcome"))
                assertEquals(3, result!!.getJSONArray("photos").length())
                val first = result.toString()
                val repeated =
                    JSONObject(api("engineer").request("/inspections/$id/finalize", "POST", "{}"))
                assertEquals(3, repeated.getJSONArray("photos").length())
                assertEquals(result.getString("received_at"), repeated.getString("received_at"))
                assertTrue(first.contains(id))
            }
            else -> error("Use phase prepare, stage or verify")
        }
    }
}
