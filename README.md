# Rodic Site Inspection

Rodic is a site-inspection and RFI workflow for construction teams. It consists of an offline-capable Android application for field engineers, a browser portal for contractors and administrators, and a Spring Boot API backed by PostgreSQL.

> **Project status:** evaluation/demo implementation. The hosted deployment configuration is prepared but is not automatically deployed by the local commands in this guide. See [`deploy/README.md`](deploy/README.md), [`submission/START-HERE.txt`](submission/START-HERE.txt), [`submission/Known-Limitations.md`](submission/Known-Limitations.md) and [`docs/VERIFICATION.md`](docs/VERIFICATION.md) before describing the project as production-ready.

## 1. Features

- **Engineer Android app:** downloads assigned RFIs, records inspection notes and decisions, captures photos and GPS (or a reason GPS is unavailable), and saves inspections locally when offline.
- **Offline-first workflow:** Room stores local work and photos are retained as files. WorkManager retries synchronization when connectivity returns.
- **Duplicate-safe synchronization:** the API uses stable inspection/photo identifiers so retries do not create duplicate inspections or duplicate photo records.
- **Conflict handling:** the backend detects stale RFI versions and competing engineer actions. Conflicting evidence is retained for review rather than silently overwriting the current RFI.
- **Contractor portal:** contractors create and submit RFIs, correct rejected work, and review outcomes.
- **Admin portal:** administrators assign engineers and manage the demo workflow.
- **Audit and evidence:** the backend stores inspection history, audit records and uploaded evidence in PostgreSQL and persistent storage.

### Variant D — resubmission limit

An RFI can have **three submissions in total**: the original submission plus at most two resubmissions. If the third submission is rejected, the RFI is permanently closed. A third submission is allowed; it is the **third rejection** that closes the RFI. The backend enforces this rule, so it cannot be bypassed by changing the browser UI.

## 2. Technology

| Component | Technology |
| --- | --- |
| Android app | Kotlin, Jetpack Compose, Room, WorkManager, CameraX |
| Contractor/admin portal | React, TypeScript, Vite |
| API | Java, Spring Boot, Spring Security, Flyway |
| Database | PostgreSQL |
| Local services | Docker Compose |
| Hosted HTTPS front end | Caddy |

## 3. Requirements on Windows

Install the following before running the project:

1. **Docker Desktop** with the Linux container engine and Docker Compose v2: <https://www.docker.com/products/docker-desktop/>.
2. **Android Studio**: <https://developer.android.com/studio>.
3. **JDK 21** for the Android/Gradle build environment used by this project. Confirm with `java -version`.
4. Android SDK platform **37.2** and Android SDK Build-Tools **36.0.0**. Install them from Android Studio → More Actions → SDK Manager. Also install Platform-Tools and Android SDK Command-line Tools, then accept SDK licences.
5. Git, if cloning the repository: <https://git-scm.com/downloads>.

The first Docker and Gradle builds require internet access to download base images and dependencies.

## 4. Run the backend and portal locally (Windows PowerShell)

All commands in this section are run from the **repository root** (the directory containing `compose.yaml`).

### 4.1 Clone and enter the repository

```powershell
git clone <YOUR_REPOSITORY_URL>
cd rodic
```

Replace `<YOUR_REPOSITORY_URL>` with the actual Git repository URL. If the cloned folder has a different name, `cd` into that folder instead.

Check that Docker is available and Docker Desktop is running:

```powershell
docker --version
docker compose version
docker info
```

If `docker info` cannot connect to the daemon, start Docker Desktop and wait until its engine reports that it is running.

### 4.2 Build and start all local services

```powershell
docker compose up --build -d
```

This starts the database, Spring Boot backend and browser portal in the background. The first build can take several minutes.

Check container status:

```powershell
docker compose ps
```

Expected local addresses:

| Service | URL / port | Use |
| --- | --- | --- |
| Contractor/admin portal | <http://localhost:3000> | Browser login for contractors and administrators |
| Backend API | `http://localhost:8080` | Android app API origin |
| PostgreSQL | `localhost:15432` | Local database access; not needed by the phone |

The backend container must be running/healthy and the portal container must be running. The Compose file publishes backend port `8080` and portal port `3000` on the host.

### 4.3 Demo accounts

The local Compose configuration enables demo mode. The seeded demo accounts are:

| Role | Username | Password |
| --- | --- | --- |
| Contractor | `contractor` | `RodicDemo!2026` |
| Engineer | `engineer` | `RodicDemo!2026` |
| Second engineer | `engineer2` | `RodicDemo!2026` |
| Administrator | `admin` | `RodicDemo!2026` |

Use the **contractor** and **admin** accounts in the browser portal. Use an **engineer** account in the Android app. The Android app rejects non-engineer accounts; its sign-in message directs contractor/admin users to the portal.

These credentials are for the local demo only. Do not use them on a public deployment.

### 4.4 View logs and stop the services

```powershell
# Backend logs
docker compose logs --tail=100 backend

# Follow backend logs live
docker compose logs -f backend

# All service logs
docker compose logs -f

# Stop containers but preserve database and evidence volumes
docker compose down
```

To start again after stopping:

```powershell
docker compose up -d
```

**Do not run `docker compose down -v`** unless you intentionally want to delete the local database and uploaded evidence volumes.

## 5. Connect the Android app to the local backend

The Android app needs a reachable backend address. The correct address depends on where the app is running.

### 5.1 Android emulator

Use:

```text
http://10.0.2.2:8080
```

`10.0.2.2` is the Android emulator's special route to the development computer's localhost. It is not the address to use on a physical phone.

### 5.2 Physical Android phone on the same Wi-Fi

1. Connect the laptop and phone to the same trusted Wi-Fi network. Do not use a guest Wi-Fi that isolates devices.
2. On the Windows laptop, open PowerShell and run:

   ```powershell
   ipconfig
   ```

3. Under **Wireless LAN adapter Wi-Fi**, find **IPv4 Address**. Example: `192.168.2.64`.
4. The phone's server address is then:

   ```text
   http://192.168.2.64:8080
   ```

   Replace the example IP with the laptop's current Wi-Fi IPv4 address. Do not use the WSL, Hyper-V, Ethernet, VPN or Bluetooth adapter address.

5. Keep Docker Desktop and the backend container running while testing.

### 5.3 Allow the backend through Windows Firewall

First test the backend on the laptop:

```powershell
Test-NetConnection localhost -Port 8080
```

Then test through the laptop's Wi-Fi IP (replace the example):

```powershell
Test-NetConnection 192.168.2.64 -Port 8080
```

Both should report `TcpTestSucceeded : True`. If localhost succeeds but the Wi-Fi IP test fails, Windows Firewall may be blocking inbound connections. On a trusted private network, open **PowerShell as Administrator** and run:

```powershell
New-NetFirewallRule `
  -DisplayName "Rodic local backend 8080" `
  -Direction Inbound `
  -Protocol TCP `
  -LocalPort 8080 `
  -Action Allow `
  -Profile Private
```

Do not expose this development HTTP backend to the public internet. Remove the rule when it is no longer needed:

```powershell
Remove-NetFirewallRule -DisplayName "Rodic local backend 8080"
```

## 6. Android sign-in and backend URL behaviour

**The backend URL is configured once per app installation. Choose it carefully before the engineer's first successful sign-in.**

1. Open the Rodic Site Inspection Android app.
2. On the sign-in screen, enter the server address from Section 5. Use only the server origin: scheme + host + optional port. Do not append `/api`, another path, query parameters or a trailing route.
3. Enter an engineer username and password. For the local demo, use `engineer` or `engineer2` and the demo password above.
4. Tap **Sign in**. The app calls the server's `/me` endpoint and verifies that the account role is `ENGINEER`.
5. After successful authentication, the app saves the URL in Android SharedPreferences and locks it for that installation. The sign-in screen displays **Server set for this installation** and the address field is disabled on subsequent sign-ins.

Examples:

| Where the app runs | Server address to enter |
| --- | --- |
| Android emulator | `http://10.0.2.2:8080` |
| Physical phone; laptop Wi-Fi IP is `192.168.2.64` | `http://192.168.2.64:8080` |
| Hosted evaluation deployment | `https://YOUR_REAL_PUBLIC_HOST` |

Local HTTP is accepted by debug builds only. Release builds require a real public HTTPS hostname.

### Why is the URL locked?

Offline inspections and their photos can remain on the phone for hours or days. Pinning one backend per installation prevents queued evidence from accidentally being uploaded to a different project/server after the address is changed. The app also prevents sign-out while an inspection is pending or needs attention.

**Do not uninstall the app, clear its storage/data, or attempt to switch servers while any inspection is pending, uploading, in conflict, or marked as needing attention.** Doing so can permanently remove local evidence. Synchronize all saved work and verify its server outcome first. This project does not provide an in-app server-switch workflow for an installation that has already been configured.

## 7. Build the Android APK

Run these commands from the repository root unless noted otherwise.

### 7.1 Configure the Android SDK

In Android Studio → More Actions → SDK Manager, install the SDK components listed in Section 3.

For the current PowerShell session, set `ANDROID_HOME` (the default Android Studio SDK location is shown below):

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
```

If Gradle cannot locate the SDK, create `android/local.properties` with the actual path on your computer:

```powershell
"sdk.dir=$($env:ANDROID_HOME.Replace('\','/'))" | Set-Content .\android\local.properties
```

`local.properties` is machine-specific and should not be committed.

Check Java:

```powershell
java -version
```

### 7.2 Build a debug APK for the emulator

```powershell
cd android
.\gradlew.bat assembleDebug
```

Output:

```text
android\app\build\outputs\apk\debug\app-debug.apk
```

The default debug URL is `http://10.0.2.2:8080`, suitable for an Android emulator.

### 7.3 Build a debug APK for a physical phone

From the `android` directory, use the laptop's current Wi-Fi IP as the build-time default. Example:

```powershell
.\gradlew.bat assembleDebug -PapiUrl=http://192.168.2.64:8080
```

Replace the IP with the actual laptop Wi-Fi IPv4 address. This build-time value pre-fills the login field; the engineer must still use the correct address on the first sign-in. The login field can be edited until the first successful sign-in, after which the address is pinned to that installation.

The debug APK output remains:

```text
app\build\outputs\apk\debug\app-debug.apk
```

### 7.4 Install the debug APK using USB

Enable Developer options and USB debugging on the phone, connect it to the laptop, and run from the `android` directory:

```powershell
adb devices
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

Alternatively, copy the APK to the phone and open it. Allow installation from that source if Android asks.

### 7.5 Release APK for hosted submission

Do not use a local IP or HTTP URL for the release APK. A release build requires a real public HTTPS API origin, Firebase Android configuration, and a signing identity stored outside the repository. Follow [`deploy/README.md`](deploy/README.md) and [`deploy/evaluation.env.example`](deploy/evaluation.env.example). Do not commit or share signing keys, signing properties, Firebase service-account JSON, or runtime secrets.

## 8. Troubleshooting

### Android says `Failed to connect to /192.168.x.x:8080`

This is a network/reachability error, not an incorrect username/password. Check in this order:

1. Confirm `docker compose ps` shows the backend running/healthy.
2. Confirm backend logs show Spring Boot started:

   ```powershell
   docker compose logs --tail=100 backend
   ```

3. Confirm the laptop can reach its backend:

   ```powershell
   Test-NetConnection localhost -Port 8080
   ```

4. Confirm the laptop Wi-Fi IP is still the one entered in the app:

   ```powershell
   ipconfig
   ```

5. Test the Wi-Fi interface:

   ```powershell
   Test-NetConnection YOUR_LAPTOP_WIFI_IP -Port 8080
   ```

6. Confirm phone and laptop are on the same non-guest Wi-Fi and that client/AP isolation is disabled.
7. Check the Windows Firewall rule in Section 5.3.
8. Check that a VPN, corporate endpoint security tool, or another firewall is not blocking local device-to-device traffic.
9. In the phone browser, try `http://YOUR_LAPTOP_WIFI_IP:8080`. A response such as HTTP 404 still proves that a TCP/HTTP server was reached; a browser connection failure does not.

### `docker compose ps` shows backend exited or restarting

```powershell
docker compose logs --tail=200 backend
docker compose logs --tail=100 db
```

Resolve the first startup error in the logs, then rebuild/restart:

```powershell
docker compose up --build -d
```

### `TcpTestSucceeded` is false for localhost

The backend is not listening on the expected host port, or the container failed. Check `docker compose ps`, `docker compose logs backend`, and the `8080:8080` port mapping in the root `compose.yaml`.

### Localhost succeeds but the laptop Wi-Fi IP test fails

This usually points to Windows Firewall, a VPN/firewall policy, or Docker Desktop network forwarding. Apply the private-network firewall rule in Section 5.3 and retest. Confirm the IP belongs to the active Wi-Fi adapter.

### Laptop tests succeed but the phone cannot connect

Confirm same Wi-Fi, no guest/client isolation, correct current laptop IP, and no VPN on either device. Some routers prevent wireless clients from reaching each other even when both show the same Wi-Fi name.

### `401` / unauthorized or invalid credentials

The backend is reachable, but the account/password may be wrong. Use the local demo credentials from Section 4.3. The demo accounts are seeded when the local database is first initialized; changing the environment password later does not automatically change already-created user passwords.

### App says to use the portal for contractor/admin accounts

This is expected. The Android app only accepts accounts with role `ENGINEER`. Use the browser portal for contractor and administrator accounts.

### App says the server is set for this installation

The installation has already completed its first successful sign-in and pinned its backend URL. This is intentional to protect offline evidence. There is no supported in-app switch. Do not clear app data or reinstall if there may be unsynchronized inspections.

### Portal opens but API actions fail

Check backend health/logs and ensure all containers are running:

```powershell
docker compose ps
docker compose logs --tail=100 backend
docker compose logs --tail=100 portal
```

### Port 3000 or 8080 is already in use

Stop the other process/service using that port, or identify it before changing Compose port mappings. The Android physical-device URL must match the host port actually published by Docker.

## 9. Demo and evaluation

Follow [`DEMO.md`](DEMO.md) for the end-to-end walkthrough, offline inspection scenario, conflicts, retry tests and Variant D resubmission demonstration. Follow [`MANUAL_TESTING.md`](MANUAL_TESTING.md) for the full checklist. Record real-device results in [`docs/VERIFICATION.md`](docs/VERIFICATION.md).

## 10. Architecture and project documentation

- [`ARCHITECTURE.md`](ARCHITECTURE.md) — components, data flow and sync behaviour.
- [`DEMO.md`](DEMO.md) — run commands, demo accounts and evaluation walkthrough.
- [`MANUAL_TESTING.md`](MANUAL_TESTING.md) — manual A–R checklist and safe cleanup.
- [`docs/API.md`](docs/API.md) — API routes and authentication.
- [`docs/REQUIREMENTS.md`](docs/REQUIREMENTS.md) — requirements.
- [`docs/VERIFICATION.md`](docs/VERIFICATION.md) — verification status and remaining gaps.
- [`deploy/README.md`](deploy/README.md) — hosted deployment and release signing.

## 11. Security and data safety

- Local demo credentials and HTTP are for a trusted development network only.
- Never expose the local development backend directly to the public internet.
- Do not commit `.runtime`, Firebase service-account JSON, signing files, private keys, or production passwords.
- Inspection photos and offline records are evidence. Never clear app data or remove Docker volumes to troubleshoot without first confirming that all required evidence is synchronized and backed up.
- For hosted evaluation, use HTTPS, unique credentials, persistent storage and backups. Review the deployment limitations before using the environment for real operational data.