package com.rodic.site

import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.FirebaseMessaging
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PushDeliveryTest {
    @Test fun realAssignmentPushReachesNotificationTray() {
        val c = ApplicationProvider.getApplicationContext<android.content.Context>()
        check(BuildConfig.fcmAppId.isNotBlank()) { "Firebase is not configured in this APK" }
        fun api(user: String) = Api(android.util.Base64.encodeToString("$user:RodicDemo!2026".toByteArray(), 2))
        val token = Tasks.await(FirebaseMessaging.getInstance().token, 45, TimeUnit.SECONDS)
        api("engineer").request("/devices", "POST", JSONObject().put("token", token).toString())
        val rfi = JSONObject(api("contractor").request("/rfis", "POST", JSONObject()
            .put("packageName", "Real FCM verification").put("chainageFrom", 12300).put("chainageTo", 12550)
            .put("layer", "WMM").put("description", "Physical-device assignment push verification").put("revision", 0).toString()))
        val id = rfi.getString("id")
        api("contractor").request("/rfis/$id/submit", "POST", "{}")
        api("admin").request("/rfis/$id/assign", "POST", "[\"engineer\"]")
        val manager = c.getSystemService(NotificationManager::class.java)
        for (n in 0 until 90) {
            if (manager.activeNotifications.any { it.id == id.hashCode() }) {
                assertTrue(manager.activeNotifications.first { it.id == id.hashCode() }.notification.contentIntent != null)
                return
            }
            Thread.sleep(1000)
        }
        fail("Real Firebase assignment notification did not arrive within 90 seconds")
    }
}
