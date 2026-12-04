package com.rodic.site

import android.content.Context
import androidx.work.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.*

class ApiFailure(val code: Int, message: String) : Exception(message)

class Api(private val auth: String, private val baseUrl: String = ConnectionConfig.baseUrl) {
  fun request(
      path: String,
      method: String = "GET",
      body: String? = null,
      file: File? = null,
  ): String {
    val c = URL(baseUrl + "/api" + path).openConnection() as HttpURLConnection
    c.requestMethod = method
    c.setRequestProperty("X-Rodic-Client", "android")
    c.connectTimeout = 15000
    c.readTimeout = 30000
    c.setRequestProperty("Authorization", "Basic $auth")
    try {
      if (file != null) {
        c.doOutput = true
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=rodic-boundary")
        c.outputStream.use { out ->
          out.write(
              "--rodic-boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"evidence.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n"
                  .toByteArray()
          )
          file.inputStream().use { it.copyTo(out) }
          out.write("\r\n--rodic-boundary--\r\n".toByteArray())
        }
      } else if (body != null) {
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toByteArray()) }
      }
      val code = c.responseCode
      val response =
          (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use {
            it.readText()
          } ?: ""
      if (code >= 400) {
        val message =
            runCatching {
                  val problem = JSONObject(response)
                  problem.optString("detail").ifBlank { problem.optString("message") }
                }
                .getOrDefault("")
                .ifBlank { "The server could not accept this request (HTTP $code)." }
        throw ApiFailure(code, message)
      }
      return response
    } finally {
      c.disconnect()
    }
  }
}

class SyncWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
  override suspend fun doWork(): Result =
      withContext(Dispatchers.IO) {
        val vault = Vault(applicationContext)
        val owner = vault.owner()
        if (owner.isBlank()) return@withContext Result.success()
        val api = Api(vault.auth())
        val store = Database.get(applicationContext).store()
        var retry = false
        for (job in store.pending(owner)) {
          try {
            val m = JSONObject(job.payload)
            var response = JSONObject(api.request("/inspections", "POST", job.payload))
            val photos = m.getJSONArray("photos")
            val uploaded = response.getJSONArray("photos")
            val present =
                (0 until uploaded.length())
                    .map { uploaded.getJSONObject(it).getString("id") }
                    .toSet()
            var count = present.size
            for (n in 0 until photos.length()) {
              val id = photos.getJSONObject(n).getString("id")
              if (id !in present) {
                val file = File(applicationContext.filesDir, "evidence/$id.jpg")
                check(file.exists()) { "Saved photo is missing; inspection retained for recovery" }
                response =
                    JSONObject(
                        api.request(
                            "/inspections/${job.id}/photos/$id",
                            "PUT",
                            file = file,
                        )
                    )
                count++
                store.progress(job.id, "PENDING", "Uploading photos", count)
              }
            }
            response = JSONObject(api.request("/inspections/${job.id}/finalize", "POST", "{}"))
            val state = response.getString("outcome")
            val receipt = buildString {
              append(
                  if (state == "ACCEPTED") "Server accepted inspection"
                  else response.optString("message", "Needs review")
              )
              if (
                  state == "ACCEPTED" &&
                      !response.isNull("message") &&
                      response.optString("message").isNotBlank()
              )
                  append("\n${response.getString("message")}")
              append("\nServer received: ${response.optString("received_at")}")
              append("\nFinalized: ${response.optString("finalized_at")}")
              if (response.optBoolean("late"))
                  append("\nFlag: received more than 24 hours after phone time.")
              if (response.optBoolean("clock_suspect"))
                  append("\nFlag: phone time is more than 5 minutes ahead of server receipt.")
            }
            store.progress(job.id, state, receipt, count)
          } catch (e: ApiFailure) {
            val transient = e.code == 408 || e.code == 429 || e.code >= 500 || e.code == 401
            store.progress(
                job.id,
                if (transient) "PENDING" else "ATTENTION",
                if (e.code == 401) "Sign in again to synchronize" else e.message ?: "Sync failed",
                job.uploaded,
            )
            retry = retry || transient
          } catch (e: Exception) {
            store.progress(
                job.id,
                "PENDING",
                e.message ?: "Waiting for connection",
                job.uploaded,
            )
            retry = true
          }
        }
        try {
          val token = applicationContext.getSharedPreferences("push", 0).getString("token", null)
          if (token != null)
              api.request("/devices", "POST", JSONObject().put("token", token).toString())
          val array = JSONArray(api.request("/rfis"))
          val rows =
              (0 until array.length()).map {
                val r = array.getJSONObject(it)
                CachedRfi(owner, r.getString("id"), r.toString())
              }
          store.replaceRequests(owner, rows)
          for (row in rows) {
            val photos = JSONArray(api.request("/rfis/${row.id}/photos"))
            val cached = JSONObject(row.payload).put("referencePhotos", photos)
            store.requests(listOf(row.copy(payload = cached.toString())))
            for (n in 0 until photos.length()) {
              val p = photos.getJSONObject(n)
              val file = File(applicationContext.filesDir, "reference/${p.getString("id")}")
              if (!file.exists()) {
                val conn =
                    URL(ConnectionConfig.baseUrl + "/api/photos/" + p.getString("id"))
                        .openConnection() as HttpURLConnection
                conn.setRequestProperty("Authorization", "Basic ${vault.auth()}")
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                try {
                  if (conn.responseCode == 200) {
                    file.parentFile!!.mkdirs()
                    val temp = File(file.path + ".tmp")
                    conn.inputStream.use { input -> temp.outputStream().use { input.copyTo(it) } }
                    check(temp.renameTo(file))
                  }
                } finally {
                  conn.disconnect()
                }
              }
            }
          }
        } catch (e: Exception) {
          retry = true
        }
        if (retry) Result.retry() else Result.success()
      }

  companion object {
    fun schedule(c: Context) {
      val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
      val wm = WorkManager.getInstance(c)
      wm.enqueueUniquePeriodicWork(
          "reconcile",
          ExistingPeriodicWorkPolicy.KEEP,
          PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
              .setConstraints(constraints)
              .build(),
      )
      wm.enqueueUniqueWork(
          "sync",
          ExistingWorkPolicy.APPEND_OR_REPLACE,
          OneTimeWorkRequestBuilder<SyncWorker>()
              .setConstraints(constraints)
              .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
              .build(),
      )
    }
  }
}

class RodicApp : android.app.Application() {
  override fun onCreate() {
    super.onCreate()
    ConnectionConfig.load(this)
    if (BuildConfig.fcmAppId.isNotBlank()) {
      com.google.firebase.FirebaseApp.initializeApp(
          this,
          com.google.firebase.FirebaseOptions.Builder()
              .setApplicationId(BuildConfig.fcmAppId)
              .setProjectId(BuildConfig.fcmProjectId)
              .setApiKey(BuildConfig.fcmApiKey)
              .setGcmSenderId(BuildConfig.fcmSenderId)
              .build(),
      )
      com.google.firebase.messaging.FirebaseMessaging.getInstance().token.addOnSuccessListener {
        getSharedPreferences("push", 0).edit().putString("token", it).apply()
        SyncWorker.schedule(this)
      }
    }
    SyncWorker.schedule(this)
  }
}

class PushService : com.google.firebase.messaging.FirebaseMessagingService() {
  override fun onNewToken(token: String) {
    getSharedPreferences("push", 0).edit().putString("token", token).apply()
    SyncWorker.schedule(this)
  }

  override fun onMessageReceived(message: com.google.firebase.messaging.RemoteMessage) {
    SyncWorker.schedule(this)
    val manager = getSystemService(android.app.NotificationManager::class.java)
    manager.createNotificationChannel(
        android.app.NotificationChannel(
            "assignments",
            "Assigned inspections",
            android.app.NotificationManager.IMPORTANCE_DEFAULT,
        )
    )
    val intent =
        android.app.PendingIntent.getActivity(
            this,
            message.data["rfiId"].hashCode(),
            android.content
                .Intent(this, MainActivity::class.java)
                .setData(android.net.Uri.parse("rodic://rfi/${message.data["rfiId"]}"))
                .putExtra("rfiId", message.data["rfiId"]),
            android.app.PendingIntent.FLAG_IMMUTABLE or
                android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
    try {
      manager.notify(
          message.data["rfiId"].hashCode(),
          android.app.Notification.Builder(this, "assignments")
              .setSmallIcon(android.R.drawable.ic_dialog_info)
              .setContentTitle("New RFI assigned")
              .setContentText("Open Rodic to download your inspection request.")
              .setContentIntent(intent)
              .setAutoCancel(true)
              .build(),
      )
    } catch (_: SecurityException) {}
  }
}
