# Evaluation procedure

Use [MANUAL_TESTING.md](MANUAL_TESTING.md) for the complete A–R checklist and safe cleanup. The hosted submission is not yet issued; see [submission/START-HERE.txt](submission/START-HERE.txt).

1. Run `docker compose up --build`. Open http://localhost:3000.
2. Sign in as contractor; create and submit an RFI. Sign in as admin and assign engineer and engineer2. Alternatively use a seeded request.
3. Install the debug APK, sign in as engineer, and sync until the request appears. Open it while online to demonstrate the edit lock; use another request for the offline-edit conflict scenario.
4. Enable airplane mode. Open the RFI, capture exactly three photos, GPS (or explain its absence), notes, and a decision. Review and save. Confirm one pending inspection and three local photos.
5. Dismiss the app, terminate its process normally, reboot, unlock, and restore connectivity. Allow WorkManager scheduling; do not depend on immediate execution.
6. In the portal check the accepted inspection and its three photos. Reopen Android and tap Sync now several times. Verify counts remain stable.
7. Substitute the actual inspection UUID in `scripts/verify-inspection.sql` and execute it using `docker compose exec -T db psql -U postgres -d rodic -v inspection_id=UUID < scripts/verify-inspection.sql`.
8. Repeat with actual Settings Force stop. Document that the OS prevents execution until the app is reopened; then verify the same cardinality and intact evidence. Do not represent this as background execution while force-stopped.

## Conflicts

Download a second request, disconnect the engineer before opening it, and edit that request in the portal. Capture and save offline. After sync, the old inspection must show CONFLICT and preserve all photos; the changed RFI must remain Submitted. Open its latest revision and create a new inspection to resolve by reinspection.

For competing engineers, preload the same RFI on both phones, save independently, synchronize one and then the other. The first committed valid inspection wins; the second retains its evidence with a conflict message. Variant A is not enabled.

## Failure scenarios

Interrupt a photo transfer and retry. Lose the finalization response and retry. Rotate the engineer password, refresh sign-in on the phone, and verify pending work is retained. Use PhotoSafetyTest for controlled low-space and interrupted-write failures; never fill a personal phone or delete retained evidence. Use only a disposable device for future-clock tests and restore automatic time afterward. Rejection requires a reason. A rejected RFI can be corrected to Draft and submitted as a new round.

Real-phone, reboot, storage-pressure, push and 2 GB memory results must be recorded in `docs/VERIFICATION.md`; source code or server integration tests alone do not prove these behaviors.

## Executable emulator checks

Build with `cd android && ./gradlew assembleDebug assembleDebugAndroidTest`, then install `android/app/build/outputs/apk/debug/app-debug.apk` and `android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` on an isolated emulator. Run from the repository root with `adb` available on PATH:

```sh
scripts/emulator-scenario.sh emulator-5556 normal
scripts/emulator-scenario.sh emulator-5556 force-stop
```

The normal mode saves synthetic photos offline, kills the background process, reboots/unlocks, restores network, and polls the server **without launching the application**. It allows up to three minutes for this emulator check; slower OEM scheduling is possible on physical devices.

The force-stop mode additionally puts the package into Android's stopped state and explicitly reopens it through instrumentation after reboot. Both modes check three unique photos and stable replay. These modes intentionally use synthetic JPEG fixtures; they do not test camera operation, GPS, swiping from Recents, or physical-phone performance.
