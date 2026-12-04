package com.rodic.site

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.LocationManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.*
import org.json.*

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (
        android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
    )
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
    setContent {
      MaterialTheme(
          colorScheme =
              lightColorScheme(primary = Color(0xFFA94F08), background = Color(0xFFF5F7F8))
      ) {
        Surface(Modifier.fillMaxSize()) { App(intent?.getStringExtra("rfiId")) }
      }
    }
  }
}

@Composable
fun App(deepLink: String? = null) {
  val c = LocalContext.current
  val vault = remember { Vault(c) }
  val store = remember { Database.get(c).store() }
  val scope = rememberCoroutineScope()
  var owner by remember { mutableStateOf(vault.owner()) }
  var error by remember { mutableStateOf("") }
  var selected by remember { mutableStateOf<JSONObject?>(null) }
  var showSync by remember { mutableStateOf(false) }
  var showAbout by remember { mutableStateOf(false) }
  var reauth by remember { mutableStateOf(false) }
  var newPassword by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  if (owner.isEmpty()) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var server by remember { mutableStateOf(ConnectionConfig.baseUrl) }
    val serverLocked = ConnectionConfig.isLocked(c)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
      Image(painterResource(R.drawable.rodic), "Rodic", Modifier.size(170.dp))
      Text("Site Inspection", style = MaterialTheme.typography.headlineMedium)
      Text("Sign in once to prepare your offline workspace.")
      OutlinedTextField(
          server,
          { server = it },
          label = { Text("Server address") },
          enabled = !busy && !serverLocked,
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
      )
      Text(
          if (serverLocked) "Server set for this installation."
          else "Use the address supplied by your project administrator.",
          style = MaterialTheme.typography.bodySmall,
      )
      OutlinedTextField(
          username,
          { username = it },
          label = { Text("Username") },
          modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
          password,
          { password = it },
          label = { Text("Password") },
          visualTransformation = PasswordVisualTransformation(),
          modifier = Modifier.fillMaxWidth(),
      )
      Text(error, color = MaterialTheme.colorScheme.error)
      Button(
          enabled = !busy,
          onClick = {
            busy = true
            scope.launch {
              try {
                withContext(Dispatchers.IO) {
                  val auth =
                      android.util.Base64.encodeToString(
                          "$username:$password".toByteArray(),
                          2,
                      )
                  val address = ConnectionConfig.normalize(server)
                  val user = JSONObject(Api(auth, address).request("/me"))
                  check(user.getString("role") == "ENGINEER") {
                    "Use the portal for contractor or administrator accounts"
                  }
                  ConnectionConfig.save(c, address)
                  vault.set(username, password)
                }
                owner = username
                SyncWorker.schedule(c)
              } catch (e: Exception) {
                error = e.message ?: "Sign-in failed"
              } finally {
                busy = false
              }
            }
          },
          modifier = Modifier.fillMaxWidth(),
      ) {
        Text("Sign in")
      }
    }
    return
  }
  if (reauth)
      AlertDialog(
          onDismissRequest = { reauth = false },
          title = { Text("Refresh sign-in for $owner") },
          text = {
            Column {
              OutlinedTextField(
                  newPassword,
                  { newPassword = it },
                  label = { Text("Password") },
                  visualTransformation = PasswordVisualTransformation(),
              )
              Text(error)
            }
          },
          confirmButton = {
            TextButton(
                onClick = {
                  scope.launch {
                    try {
                      withContext(Dispatchers.IO) {
                        val auth =
                            android.util.Base64.encodeToString(
                                "$owner:$newPassword".toByteArray(),
                                2,
                            )
                        Api(auth).request("/me")
                        vault.set(owner, newPassword)
                      }
                      reauth = false
                      newPassword = ""
                      SyncWorker.schedule(c)
                    } catch (e: Exception) {
                      error = e.message ?: "Sign-in failed"
                    }
                  }
                }
            ) {
              Text("Sign in")
            }
          },
          dismissButton = { TextButton(onClick = { reauth = false }) { Text("Cancel") } },
      )
  val rows by store.requests(owner).collectAsState(initial = emptyList())
  val jobs by store.jobs(owner).collectAsState(initial = emptyList())
  val pending = jobs.filter { it.state == "PENDING" }
  val remainingPhotos = pending.sumOf {
    (JSONObject(it.payload).getJSONArray("photos").length() - it.uploaded).coerceAtLeast(0)
  }
  if (showAbout)
      AlertDialog(
          onDismissRequest = { showAbout = false },
          title = { Text("Rodic — Site Inspection") },
          text = {
            Column {
              Image(
                  painterResource(R.drawable.rodic),
                  "Rodic",
                  Modifier.size(150.dp).background(Color.White),
              )
              Text("Version ${BuildConfig.VERSION_NAME} · Evaluation build")
              Text(
                  "Your saved inspections stay on this phone until the server confirms their outcome."
              )
              Text(
                  "Variant D: two resubmissions maximum. The third rejection closes the request permanently.",
                  Modifier.padding(top = 12.dp),
              )
            }
          },
          confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Close") } },
      )
  LaunchedEffect(deepLink, rows) {
    if (deepLink != null && selected == null) {
      rows.find { it.id == deepLink }?.let { selected = JSONObject(it.payload) }
    }
  }
  val inspect = selected
  if (inspect != null) {
    InspectionScreen(
        owner,
        inspect,
        onBack = { selected = null },
        onSaved = {
          selected = null
          showSync = true
        },
    )
    return
  }
  Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp)) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Image(
          painterResource(R.drawable.rodic),
          "Rodic",
          Modifier.size(64.dp).background(Color.White),
      )
      TextButton(onClick = { showAbout = true }) { Text("About") }
      TextButton(
          onClick = {
            if (jobs.any { it.state == "PENDING" || it.state == "ATTENTION" })
                error = "Synchronize saved inspections before signing out."
            else {
              vault.clear()
              owner = ""
            }
          }
      ) {
        Text("Sign out")
      }
    }
    Text(
        if (showSync) "Sync centre" else "Assigned inspections",
        style = MaterialTheme.typography.headlineMedium,
    )
    Text(
        "$owner · ${pending.size} inspections waiting · $remainingPhotos photos remaining",
        style = MaterialTheme.typography.bodyMedium,
    )
    TextButton(onClick = { reauth = true }) { Text("Refresh sign-in") }
    Row {
      TextButton(onClick = { showSync = !showSync }) {
        Text(if (showSync) "Assigned RFIs" else "Sync & history")
      }
      TextButton(onClick = { SyncWorker.schedule(c) }) { Text("Sync now") }
    }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    if (showSync) {
      LazyColumn {
        items(jobs, key = { it.id }) { job ->
          val m = JSONObject(job.payload)
          Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Column(Modifier.padding(16.dp)) {
              Text(
                  m.optString("decision"),
                  style = MaterialTheme.typography.titleMedium,
              )
              Text(
                  when (job.state) {
                    "ACCEPTED" -> "Accepted by server"
                    "CONFLICT" -> "Uploaded · conflict needs review"
                    "ATTENTION" -> "Saved locally · needs attention"
                    else -> "Saved locally · waiting to sync"
                  }
              )
              Text(job.message)
              Text("${job.uploaded}/${m.getJSONArray("photos").length()} photos uploaded")
              Text(
                  "Phone time: ${m.getString("deviceTime")}",
                  style = MaterialTheme.typography.bodySmall,
              )
              if (job.state == "ATTENTION")
                  TextButton(
                      onClick = {
                        scope.launch {
                          store.retry(job.id)
                          SyncWorker.schedule(c)
                        }
                      }
                  ) {
                    Text("Retry saved upload")
                  }
              if (job.state == "CONFLICT" || job.state == "ATTENTION")
                  Text(
                      "Your evidence remains saved. Open the current RFI to inspect again.",
                      color = MaterialTheme.colorScheme.error,
                  )
            }
          }
        }
      }
    } else {
      var search by remember { mutableStateOf("") }
      var onlyOpen by remember { mutableStateOf(false) }
      OutlinedTextField(
          search,
          { search = it },
          label = { Text("Search package, layer or RFI") },
          modifier = Modifier.fillMaxWidth(),
      )
      FilterChip(
          selected = onlyOpen,
          onClick = { onlyOpen = !onlyOpen },
          label = { Text("Awaiting inspection") },
      )
      if (rows.isEmpty())
          Text(
              "No downloaded requests yet. Connect to the server and tap Sync now.",
              Modifier.padding(vertical = 24.dp),
          )
      LazyColumn {
        items(
            rows.filter {
              val request = JSONObject(it.payload)
              val label = "RFI-${request.getInt("number").toString().padStart(4, '0')}"
              (label.contains(search.trim(), true) || it.payload.contains(search.trim(), true)) &&
                  (!onlyOpen || request.getString("status") == "Submitted")
            },
            key = { it.id },
        ) { row ->
          val r = JSONObject(row.payload)
          Card(
              Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable {
                if (
                    jobs.any {
                      (it.state == "PENDING" || it.state == "ATTENTION") &&
                          JSONObject(it.payload).getString("rfiId") == r.getString("id")
                    }
                )
                    showSync = true
                else selected = r
              }
          ) {
            Column(Modifier.padding(16.dp)) {
              Text(
                  "RFI-${r.getInt("number").toString().padStart(4,'0')} · ${r.getString("layer")}",
                  style = MaterialTheme.typography.titleMedium,
              )
              Text(
                  r.getString("package_name") +
                      " · " +
                      chain(r.getInt("chainage_from")) +
                      "–" +
                      chain(r.getInt("chainage_to"))
              )
              Text(r.getString("status") + if (r.optBoolean("overdue")) " · Overdue" else "")
              Text(
                  "Details available offline",
                  style = MaterialTheme.typography.bodySmall,
              )
            }
          }
        }
      }
    }
  }
}

fun chain(n: Int) = "${n/1000}+${(n%1000).toString().padStart(3,'0')}"

@Composable
fun InspectionScreen(owner: String, r: JSONObject, onBack: () -> Unit, onSaved: () -> Unit) {
  val c = LocalContext.current
  val scope = rememberCoroutineScope()
  val store = remember { Database.get(c).store() }
  var draft by remember {
    mutableStateOf(
        JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("photos", JSONArray())
            .put("notes", "")
            .put("reason", "")
            .put("decision", "Approved")
            .put("gpsReason", "")
            .put("base", JSONObject(r.toString()))
    )
  }
  var loaded by remember { mutableStateOf(false) }
  var camera by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  var confirm by remember { mutableStateOf(false) }
  fun updateValues(values: JSONObject) {
    draft =
        JSONObject(draft.toString()).apply {
          values.keys().forEach { key -> put(key, values.get(key)) }
        }
    val snapshot = draft.toString()
    scope.launch {
      try {
        store.draft(Draft(owner, r.getString("id"), snapshot))
      } catch (e: Exception) {
        error = "Draft could not be saved: ${e.message}"
      }
    }
  }
  fun update(key: String, value: Any) = updateValues(JSONObject().put(key, value))
  LaunchedEffect(r.getString("id")) {
    val saved = store.draft(owner, r.getString("id"))
    if (saved != null) draft = JSONObject(saved.payload)
    loaded = true
    if (r.getString("status") == "Submitted") {
      withContext(Dispatchers.IO) {
        runCatching {
          Api(Vault(c).auth())
              .request(
                  "/rfis/${r.getString("id")}/start",
                  "POST",
                  JSONObject()
                      .put(
                          "revision",
                          (draft.optJSONObject("base") ?: r).getInt("revision"),
                      )
                      .toString(),
              )
        }
      }
    }
  }
  val permission =
      rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
          grants ->
        if (grants[Manifest.permission.CAMERA] == true) camera = true
      }
  if (camera) {
    CameraScreen(
        onClose = { camera = false },
        onPhoto = { file ->
          scope.launch {
            try {
              val spec = withContext(Dispatchers.IO) { retainPhoto(c, file) }
              val photos = JSONArray(draft.getJSONArray("photos").toString()).put(spec)
              val updated = JSONObject(draft.toString()).put("photos", photos)
              store.draft(Draft(owner, r.getString("id"), updated.toString()))
              draft = updated
              camera = false
            } catch (e: Exception) {
              error = e.message ?: "Photo could not be saved"
              camera = false
            }
          }
        },
    )
    return
  }
  if (!loaded) return
  Column(
      Modifier.fillMaxSize()
          .statusBarsPadding()
          .navigationBarsPadding()
          .verticalScroll(rememberScrollState())
          .padding(20.dp)
  ) {
    TextButton(onClick = onBack) { Text("Back to assignments") }
    Text("RFI-${r.getInt("number")}", style = MaterialTheme.typography.headlineMedium)
    Text("${r.getString("package_name")} · ${r.getString("layer")}")
    Text("${chain(r.getInt("chainage_from"))}–${chain(r.getInt("chainage_to"))}")
    Text(r.getString("description"), Modifier.padding(vertical = 16.dp))
    val refs = r.optJSONArray("referencePhotos") ?: JSONArray()
    for (n in 0 until refs.length()) {
      val photo = refs.getJSONObject(n)
      val f = File(c.filesDir, "reference/${photo.getString("id")}")
      if (f.exists()) {
        val b =
            remember(f.path) {
              BitmapFactory.decodeFile(
                  f.path,
                  BitmapFactory.Options().apply { inSampleSize = 4 },
              )
            }
        if (b != null)
            Image(
                b.asImageBitmap(),
                "Contractor photo",
                Modifier.fillMaxWidth().height(150.dp),
            )
      } else Text("Contractor photo not downloaded yet")
    }
    Text("Revision ${r.getInt("revision")} · ${r.getString("status")}")
    Text(
        "Submission ${r.getInt("round")} · ${(r.getInt("round") - 1).coerceIn(0, 2)} of 2 resubmissions used"
    )
    if ((draft.optJSONObject("base") ?: r).getInt("revision") != r.getInt("revision"))
        Text(
            "This draft inspected revision ${(draft.optJSONObject("base")?:r).getInt("revision")}. The displayed current request changed; this evidence will need review.",
            color = MaterialTheme.colorScheme.error,
        )
    if (r.getString("status") != "Submitted") {
      Text(
          if (r.getString("status") == "Closed")
              "Closed — resubmission limit reached. The third rejection is final."
          else "This submission is already decided. Synchronize to see the latest request."
      )
      return@Column
    }
    if (r.getInt("round") >= 3)
        Text("Final inspection opportunity: rejection will close this request permanently.")
    if (android.os.StatFs(c.filesDir.path).availableBytes < 100L * 1024 * 1024)
        Text(
            "Storage is low. Saved inspections will be kept.",
            color = MaterialTheme.colorScheme.error,
        )
    Text(
        "${draft.getJSONArray("photos").length()} photos saved on this phone",
        Modifier.padding(top = 16.dp),
    )
    Button(
        enabled = !busy && draft.getJSONArray("photos").length() < 20,
        onClick = {
          if (
              ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) ==
                  PackageManager.PERMISSION_GRANTED
          )
              camera = true
          else permission.launch(arrayOf(Manifest.permission.CAMERA))
        },
    ) {
      Text("Take photo")
    }
    OutlinedTextField(
        draft.optString("notes"),
        { update("notes", it) },
        label = { Text("Inspection notes") },
        modifier = Modifier.fillMaxWidth(),
        minLines = 3,
    )
    Button(
        onClick = {
          if (
              ContextCompat.checkSelfPermission(
                  c,
                  Manifest.permission.ACCESS_FINE_LOCATION,
              ) != PackageManager.PERMISSION_GRANTED
          ) {
            permission.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                )
            )
            error = "Grant location access, then tap Capture GPS again."
          } else {
            try {
              val manager = c.getSystemService(LocationManager::class.java)
              val provider =
                  if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER))
                      LocationManager.GPS_PROVIDER
                  else LocationManager.NETWORK_PROVIDER
              error = "Finding your location…"
              androidx.core.location.LocationManagerCompat.getCurrentLocation(
                  manager,
                  provider,
                  null as android.os.CancellationSignal?,
                  ContextCompat.getMainExecutor(c),
              ) { loc ->
                if (loc != null) {
                  updateValues(
                      JSONObject()
                          .put("latitude", loc.latitude)
                          .put("longitude", loc.longitude)
                          .put("accuracy", loc.accuracy.toDouble())
                          .put("gpsTime", Instant.ofEpochMilli(loc.time).toString())
                  )
                  error = ""
                } else error = "GPS unavailable. Enter a reason below."
              }
            } catch (e: Exception) {
              error = e.message ?: "GPS unavailable"
            }
          }
        }
    ) {
      Text("Capture GPS")
    }
    Text(
        if (draft.has("latitude"))
            "${draft.getDouble("latitude")}, ${draft.getDouble("longitude")} · ±${draft.optDouble("accuracy")} m"
        else "GPS not yet captured"
    )
    if (!draft.has("latitude"))
        OutlinedTextField(
            draft.optString("gpsReason"),
            { update("gpsReason", it) },
            label = { Text("Reason GPS is unavailable") },
            modifier = Modifier.fillMaxWidth(),
        )
    Row {
      listOf("Approved", "Rejected").forEach { choice ->
        FilterChip(
            selected = draft.getString("decision") == choice,
            onClick = { update("decision", choice) },
            label = { Text(choice) },
            modifier = Modifier.padding(end = 8.dp),
        )
      }
    }
    if (draft.getString("decision") == "Rejected")
        OutlinedTextField(
            draft.optString("reason"),
            { update("reason", it) },
            label = { Text("Rejection reason") },
            modifier = Modifier.fillMaxWidth(),
        )
    if (error.isNotEmpty())
        Text(
            error,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(vertical = 12.dp),
        )
    Button(
        enabled = !busy,
        onClick = {
          if (draft.getString("decision") == "Rejected" && draft.optString("reason").isBlank())
              error = "Enter a rejection reason."
          else if (!draft.has("latitude") && draft.optString("gpsReason").isBlank())
              error = "Capture GPS or enter a reason it is unavailable."
          else confirm = true
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
      Text("Review & save inspection")
    }
    Text(
        "Evidence is saved locally and uploads when a connection is available.",
        style = MaterialTheme.typography.bodySmall,
    )
  }
  if (confirm)
      AlertDialog(
          onDismissRequest = { confirm = false },
          title = { Text("Save ${draft.getString("decision").lowercase()} inspection?") },
          text = {
            Text(
                "${draft.getJSONArray("photos").length()} photos will be included. The queued decision cannot be edited."
            )
          },
          dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep editing") } },
          confirmButton = {
            TextButton(
                onClick = {
                  confirm = false
                  busy = true
                  scope.launch {
                    try {
                      val base = draft.optJSONObject("base") ?: r
                      val manifest =
                          JSONObject(draft.toString())
                              .put("rfiId", base.getString("id"))
                              .put("revision", base.getInt("revision"))
                              .put("round", base.getInt("round"))
                              .put("assignmentVersion", base.getInt("assignment_version"))
                              .put("deviceTime", Instant.now().toString())
                              .put("timezone", java.time.ZoneId.systemDefault().id)
                      manifest.remove("base")
                      withContext(Dispatchers.IO) {
                        for (n in 0 until manifest.getJSONArray("photos").length()) {
                          val id = manifest.getJSONArray("photos").getJSONObject(n).getString("id")
                          check(File(c.filesDir, "evidence/$id.jpg").exists()) {
                            "A photo is unavailable; inspection was not queued"
                          }
                        }
                        store.save(
                            Job(manifest.getString("id"), owner, manifest.toString()),
                            r.getString("id"),
                        )
                      }
                      SyncWorker.schedule(c)
                      onSaved()
                    } catch (e: Exception) {
                      error = e.message ?: "Not saved. Retry."
                    } finally {
                      busy = false
                    }
                  }
                }
            ) {
              Text("Save on this phone")
            }
          },
      )
}

@Composable
fun CameraScreen(onClose: () -> Unit, onPhoto: (File) -> Unit) {
  val c = LocalContext.current
  val lifecycle = LocalLifecycleOwner.current
  val capture = remember {
    ImageCapture.Builder().setTargetResolution(android.util.Size(1600, 1200)).build()
  }
  val preview = remember { Preview.Builder().build() }
  val future = remember { ProcessCameraProvider.getInstance(c) }
  var disposed = remember { false }
  DisposableEffect(capture) {
    onDispose {
      disposed = true
      if (future.isDone) runCatching { future.get().unbind(preview, capture) }
    }
  }
  var error by remember { mutableStateOf("") }
  var saving by remember { mutableStateOf(false) }
  Column(Modifier.fillMaxSize().statusBarsPadding()) {
    AndroidView(
        factory = { context ->
          PreviewView(context).also { view ->
            future.addListener(
                {
                  try {
                    if (disposed) return@addListener
                    val provider = future.get()
                    preview.setSurfaceProvider(view.surfaceProvider)
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycle,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        capture,
                    )
                  } catch (e: Exception) {
                    error = e.message ?: "Camera unavailable"
                  }
                },
                ContextCompat.getMainExecutor(context),
            )
          }
        },
        modifier = Modifier.weight(1f),
    )
    Text(error)
    Row(Modifier.padding(20.dp)) {
      TextButton(onClick = onClose) { Text("Cancel") }
      Button(
          enabled = !saving,
          onClick = {
            saving = true
            val raw = File(c.filesDir, "capture-${UUID.randomUUID()}.jpg")
            capture.takePicture(
                ImageCapture.OutputFileOptions.Builder(raw).build(),
                ContextCompat.getMainExecutor(c),
                object : ImageCapture.OnImageSavedCallback {
                  override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    onPhoto(raw)
                  }

                  override fun onError(e: ImageCaptureException) {
                    error = e.message ?: "Capture failed"
                    saving = false
                  }
                },
            )
          },
      ) {
        Text("Capture photo")
      }
    }
  }
}
