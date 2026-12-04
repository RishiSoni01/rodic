# Rodic Site Inspection — demo and evaluation guide

This guide covers local startup, browser and Android sign-in, the offline inspection scenario, conflict handling, Variant D, and troubleshooting. For the complete A–R manual test checklist and safe cleanup, see [`MANUAL_TESTING.md`](MANUAL_TESTING.md).

## 1. Start the local environment

Prerequisites: Docker Desktop is running and the terminal is in the repository root (the folder containing `compose.yaml`). On Windows PowerShell:

```powershell
docker compose up --build -d
docker compose ps
```

Wait until the backend is running/healthy. If it does not start:

```powershell
docker compose logs --tail=150 backend
docker compose logs --tail=100 db
```

Open the portal at <http://localhost:3000>. The API is published on port `8080`; PostgreSQL is published locally on port `15432`.

Stop the local environment without deleting its data:

```powershell
docker compose down
```

Do not use `docker compose down -v` during evaluation; it removes database and evidence volumes.

## 2. Demo accounts and which app to use

| Role | Username | Password | Where to sign in |
| --- | --- | --- | --- |
| Contractor | `contractor` | `RodicDemo!2026` | Browser portal: <http://localhost:3000> |
| Engineer | `engineer` | `RodicDemo!2026` | Android APK |
| Second engineer | `engineer2` | `RodicDemo!2026` | Android APK |
| Administrator | `admin` | `RodicDemo!2026` | Browser portal: <http://localhost:3000> |

The Android app accepts engineer accounts only. Contractor and administrator accounts must use the web portal.

For a phone browser on the same Wi-Fi as the laptop, the portal URL is `http://YOUR_LAPTOP_WIFI_IP:3000`. Find the laptop's Wi-Fi IPv4 address with `ipconfig` and use the **Wireless LAN adapter Wi-Fi** address, not WSL/Hyper-V/VPN/Ethernet.

## 3. Build and install the Android debug APK

Install JDK 21, Android Studio, Android SDK platform 37.2, Build-Tools 36.0.0 and Platform-Tools. In Android Studio's SDK Manager, accept the SDK licences.

From PowerShell at the repository root:

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd android
.\gradlew.bat assembleDebug
```

For an Android emulator, the default API URL is `http://10.0.2.2:8080`.

For a physical phone, find the laptop Wi-Fi IPv4 address using `ipconfig`. Example if the laptop address is `192.168.2.64`:

```powershell
.\gradlew.bat assembleDebug -PapiUrl=http://192.168.2.64:8080
```

The build-time URL is a default/prefill. The engineer must still confirm the correct URL at first sign-in. APK output:

```text
app\build\outputs\apk\debug\app-debug.apk
```

Install over USB (with USB debugging enabled):

```powershell
adb devices
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

Or copy the APK to the phone and install it manually.

## 4. First Android sign-in: choose the backend URL carefully

**The backend URL can be configured only once per app installation.** The first successful engineer sign-in saves and locks it. This protects offline inspection records and queued photos from accidentally being sent to another project's backend.

Choose the URL according to where the app runs:

| App location | Server address |
| --- | --- |
| Android emulator | `http://10.0.2.2:8080` |
| Physical phone; laptop Wi-Fi IP is `192.168.2.64` | `http://192.168.2.64:8080` |
| Hosted evaluation | `https://YOUR_REAL_PUBLIC_HOST` |

On the login screen:

1. Enter the complete server origin, including `http://` or `https://` and port if needed.
2. Do **not** add `/api`, `/me`, a query string, or another path. Example: `http://192.168.2.64:8080`.
3. Enter `engineer` or `engineer2` and the demo password.
4. Tap **Sign in**.
5. The app contacts `/me`, verifies that the account role is `ENGINEER`, then saves the URL and locks it.
6. On later sign-ins, the URL is displayed as set for the installation and the field is disabled.

Local HTTP is permitted in debug builds only. A release APK requires a public HTTPS API address.

**Do not uninstall the app, clear its storage, or try to switch backend while there is pending, uploading, conflicted or attention-required evidence.** The app blocks sign-out while pending/attention work exists. Synchronize and verify all evidence on the server before any deliberate device reset. There is no supported in-app backend-switch operation after the URL has been pinned.

## 5. Contractor creates an RFI; admin assigns an engineer

1. Open the portal at <http://localhost:3000>.
2. Sign in as `contractor`.
3. Create an RFI with package, chainage range, layer, description and any reference photos.
4. Submit the RFI.
5. Sign out and sign in as `admin`.
6. Assign the RFI to `engineer` or `engineer2` (or use an already seeded/assigned request).
7. Open the Android app and sign in as the assigned engineer.
8. Tap **Sync now** and wait for the assigned RFI to download.

## 6. Main offline inspection scenario

This is the key panel demonstration. Use a real Android phone for camera/GPS testing and make sure the app has already signed in and downloaded an assigned RFI while online.

1. Open the assigned RFI while online. The app may show the edit lock/current server state.
2. Enable airplane mode. Confirm Wi-Fi/mobile data are off.
3. Open the RFI and create an inspection.
4. Capture exactly **three photos** using the camera.
5. Capture GPS. If GPS is unavailable, enter a truthful reason rather than inventing coordinates.
6. Enter inspection notes and choose the decision. A rejection requires a reason.
7. Review and save the inspection on the phone. Confirm the sync centre shows one pending inspection and three local photos.
8. Close the app and reboot the phone. Unlock it after restart.
9. Restore network connectivity. Keep the app installed and its data intact. Allow Android WorkManager to run; background execution is scheduled by Android and may not be immediate.
10. Open the app if needed and tap **Sync now**. Wait for the inspection and all three photos to be accepted by the server.
11. In the portal, open the inspection and verify its decision and three photos.
12. Tap **Sync now** several more times. Confirm that the server still has exactly one inspection and three photos (no duplicates).

For a database-level check, replace `UUID` with the actual inspection UUID and run from the repository root:

```powershell
# PowerShell: use the script file as stdin
docker compose exec -T db psql -U postgres -d rodic -v inspection_id=UUID < scripts/verify-inspection.sql
```

The expected result is one inspection with three unique photo records for that inspection.

### Force-stop distinction

Android's **Settings → Apps → Rodic → Force stop** puts the package into a stopped state. Android prevents scheduled background work from running until the user launches the app again. If testing force-stop, reopen the app after restoring connectivity, then tap Sync now and verify the same inspection/photo counts. Do not claim that WorkManager ran while the package remained force-stopped.

The repository also includes emulator automation. See the executable emulator checks at the end of this guide and `MANUAL_TESTING.md`.

## 7. Conflict demonstrations

### Contractor edits while engineer is offline

1. Download a second assigned RFI to the engineer's phone while online.
2. Disconnect the phone before opening/inspecting that RFI.
3. While the phone is offline, use the contractor portal to edit and resubmit the RFI.
4. On the phone, save an inspection against the previously downloaded version.
5. Restore connectivity and sync.
6. The stale inspection should be marked `CONFLICT`; the submitted evidence/photos remain preserved, and the newer RFI remains current in the portal.
7. Download/open the current RFI revision and perform a new inspection against it.

### Two engineers act on the same RFI

1. Preload the same RFI on two engineer installations.
2. Save an inspection independently on both devices while offline.
3. Synchronize one device first.
4. Synchronize the second device.
5. The first valid committed action wins. The second is retained with a conflict outcome rather than overwriting the first decision.

## 8. Variant D — demonstrate the resubmission limit

Variant D allows three submissions total: original + two resubmissions.

1. Contractor creates and submits an RFI (submission 1).
2. Engineer rejects it with a reason.
3. Contractor corrects the rejected RFI and resubmits it (submission 2 / first resubmission).
4. Engineer rejects it again with a reason.
5. Contractor corrects and resubmits it again (submission 3 / second and final resubmission).
6. Engineer rejects the third submission.
7. The backend permanently closes the RFI. A further correction/resubmission must be rejected by the server.

A third submission is allowed. **The third rejection**, not the act of making the third submission, closes the RFI. Previous inspection decisions and audit history must remain available. The backend enforces the maximum; the portal UI alone is not the security boundary.

## 9. Troubleshooting failed Android connection

If the Android app shows `Failed to connect to /192.168.x.x:8080`, the phone could not establish a network connection to the backend. This usually happens before username/password authentication.

### A. Check Docker and Spring Boot

From the repository root:

```powershell
docker compose ps
docker compose logs --tail=100 backend
```

The backend must be running/healthy. Logs should show that Spring Boot started and its embedded server is listening on port 8080. If it exited or is restarting, inspect the first startup error and run:

```powershell
docker compose up --build -d
```

### B. Test the backend from the laptop

```powershell
Test-NetConnection localhost -Port 8080
```

Expected: `TcpTestSucceeded : True`.

If false, check backend container status, logs and the root `compose.yaml` port mapping (`8080:8080`).

### C. Check the laptop Wi-Fi IP and test it

```powershell
ipconfig
```

Find **Wireless LAN adapter Wi-Fi → IPv4 Address**. Do not use the WSL/Hyper-V adapter IP. Then run, replacing the sample IP:

```powershell
Test-NetConnection 192.168.2.64 -Port 8080
```

Expected: `TcpTestSucceeded : True`.

If localhost works but this fails, add the private-network firewall rule from `README.md` Section 5.3. Also check VPN/firewall software and Docker Desktop networking.

### D. Check phone network

- Phone and laptop must be on the same trusted Wi-Fi.
- Avoid guest Wi-Fi; guest networks often block devices from talking to one another.
- Router/AP client isolation must be disabled.
- Disconnect VPNs temporarily while testing local LAN access.
- Recheck the laptop's Wi-Fi IP; it may have changed after reconnecting to Wi-Fi.

### E. Check the exact URL in the login field

For a laptop Wi-Fi IP of `192.168.2.64`, enter:

```text
http://192.168.2.64:8080
```

Do not use `localhost` or `127.0.0.1` on the phone; those addresses refer to the phone itself. Do not append `/api` or `/me`.

A browser response such as HTTP 404 still indicates that the phone reached an HTTP server. A browser connection failure indicates a network/port issue.

### F. Check Windows Firewall

On PowerShell **Run as Administrator**, for a trusted private network only:

```powershell
New-NetFirewallRule `
  -DisplayName "Rodic local backend 8080" `
  -Direction Inbound `
  -Protocol TCP `
  -LocalPort 8080 `
  -Action Allow `
  -Profile Private
```

Do not open this development port to the public internet. Remove the rule when finished:

```powershell
Remove-NetFirewallRule -DisplayName "Rodic local backend 8080"
```

### G. Distinguish connection errors from login errors

- `Failed to connect` / timeout: network, Docker port publishing, firewall or server availability.
- HTTP `401` / invalid credentials: the server was reached; check username/password.
- Message to use the portal for contractor/admin: expected; Android requires an engineer role.
- Message that the server is set for this installation: the backend URL has already been pinned after successful sign-in.

## 10. Safe cleanup and evidence preservation

- `docker compose down` stops local services but preserves named volumes.
- `docker compose down -v` deletes database and evidence volumes. Do not use during evaluation unless intentionally resetting all demo data.
- Do not clear Android app storage or uninstall while local inspections/photos are unsynchronized.
- If a sync fails, inspect the Sync centre, retry saved uploads when offered, and verify server-side records before any reset.
- Record real-phone reboot, storage, push notification and low-memory results in `docs/VERIFICATION.md`. Emulator automation and server tests do not prove physical-device behaviour.

## 11. Executable emulator checks

Build debug and instrumentation APKs from `android`:

```sh
./gradlew assembleDebug assembleDebugAndroidTest
```

Install the APKs on an isolated emulator, ensure `adb` is on PATH, and run from the repository root:

```sh
scripts/emulator-scenario.sh emulator-5556 normal
scripts/emulator-scenario.sh emulator-5556 force-stop
```

Normal mode saves synthetic photos offline, kills the background process, reboots/unlocks, restores network, and polls the server without launching the application. The force-stop mode additionally places the package in Android's stopped state and explicitly reopens it through instrumentation after reboot. Both modes check three unique photos and stable replay. These tests use synthetic JPEG fixtures; they do not test camera operation, GPS, swiping from Recents or physical-phone performance.