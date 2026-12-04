# Executed verification

Recorded **3 December 2026 (Asia/Kolkata)**. **Hosted submission not ready.** This report distinguishes current source/build checks from earlier device evidence. No zero-bug or Rodic-acceptance guarantee is made.

## Current artifact

- Local manual-testing APK: `artifacts/rodic-demo.apk`, version **1.0.1**, version code **2**, package `com.rodic.site`, minimum Android 8/API 26.
- Size: **20,105,241 bytes**. SHA-256: `8d53b2205db411e2ae14c57831d7f221470c89684506ccdbe65067a3b38d10e2`.
- Fresh debug build with matching Firebase Android configuration. Debug signature verified with `apksigner`; it is **not a signed release submission** and has not been installed for a new device walkthrough in this pass.
- Public evaluation origin, deployed reviewer accounts, availability period and release APK are not yet issued. The release signing identity is private outside the source tree. Its existence does not prove a release build or installation.
- The local Firebase-enabled Compose environment was rebuilt with current source. PostgreSQL, backend and portal are healthy; API health and portal HTTP 200 verified. Existing data/evidence volumes were preserved. A read-only post-rebuild check confirmed the prior physical inspection still has one accepted attempt and three distinct photo rows; see [preservation check](verification/submission-preserved-evidence.txt).

## Current automated checks

| Check | Actual result | Evidence |
|---|---|---|
| Backend against real PostgreSQL | **17 passed**, zero failures/errors/skips: Policy 2, Integration 9, HTTP 3, Notifications 3 | [Full run](verification/submission-backend.txt), individual JUnit reports in `verification/` |
| Android debug assembly and unit test | **Passed**, 1 unit test | [Gradle run](verification/submission-android.txt) |
| Android lint | **0 errors, 17 warnings**; not warning-free | Same run; detailed generated report in `android/app/build/reports/` |
| Portal TypeScript/Vite build | **Passed** | [Portal run](verification/submission-portal.txt) |
| Firebase configuration helper | **3 passed** in earlier configuration pass | [Helper results](verification/firebase-configuration-tests.txt) |
| Local Compose build/start | **Passed**, all three services healthy | [Compose run](verification/submission-compose.txt) |
| Deployment Compose configuration | `config --quiet` passed with disposable validation values | Syntax/configuration only; no public deployment was tested |
| APK signature | Debug APK verification passed | [Signature metadata](verification/submission-debug-signature.txt) |

Backend coverage includes status flow, resubmission, immutable operation fingerprints, duplicate/concurrent manifest and finalization retries, assignment/content conflicts, missing/corrupt photo recovery, file hash checks, actual truncated TCP multipart upload followed by retry, malformed input, HTTP authorization and transactional audit mutation denial. Notification tests cover durable dispatch decisions, transient retry and invalid-token handling; these are not live Firebase delivery tests. Timestamp tests cover overdue, future-clock suspicion and late receipt/finalization.

The latest backend suite ran against `rodic_seedcheck`. An earlier container regression also passed 17 tests. No additional device/emulator loops were run in this final preparation pass, as requested.

## Earlier physical-device evidence

Device: **Moto G34 5G, Android 15, approximately 8 GB RAM**. It is not a 2 GB performance test device.

- Real CameraX capture, Room durability and three photo-safety instrumentation checks passed. The component runner prints `OK (6 tests)`, but GPS was assumption-skipped: **five actual passes and one skipped GPS check**, not six successful behaviors. [Component evidence](verification/physical-components.txt).
- A genuine camera inspection with three photos survived a simulated network outage (backend paused), Settings force-stop and explicit reopening. The server retained exactly one inspection and three unique photos, verified bytes/SHA-256, and unchanged replay. Inspection UUID: `673ce5f4-31a0-4885-b4b1-bd8550210c70`. [Recovery evidence](verification/physical-camera-recovery.txt).
- This used an earlier debug artifact, not the refreshed version 1.0.1 or a future release. It was not an airplane-mode/reboot test: backend unavailability preserved wireless ADB.
- GPS was enabled but no fix was obtained. The later GPS test assumption-skipped again. [No-fix evidence](verification/physical-gps-no-fix.txt).
- The planned physical reboot check did not execute because wireless ADB was already offline. No reboot success is claimed.
- Real FCM notification delivery/tap navigation has not been verified. Firebase client/backend project configuration is present; credentials remain outside the repository.

## Earlier emulator/browser evidence

An Android 35 x86_64 emulator configured with 2048 MB RAM passed normal process-death/reboot/background recovery and true-force-stop/reopen recovery with synthetic image fixtures on an earlier APK. These are distinct from physical camera, GPS, OEM scheduling and 2 GB hardware performance. See `verification/android-background-reboot.txt`, `android-force-stop-reboot.txt`, `server-cardinality.txt` and `evidence-integrity.txt`.

Prior browser checks exercised contractor login, create/submit and audit views against the local backend. The current portal build includes inspection UUID/photo counts and improved dialogs/navigation. A fresh complete keyboard/mobile accessibility walkthrough remains manual test R.

## Document and package checks

The ten-page draft evaluation PDF was rendered and every page visually inspected after layout/font corrections. All A–R manual tests and the panel walkthrough are included. Submission-file checksums and the refreshed debug APK checksum were verified. No release APK is present under a submission filename.

## Pending acceptance checks and boundaries

1. Authorized public HTTPS deployment, persistent hosted storage, external reachability, reviewer accounts, backups/restore and availability period.
2. Build release APK against that verified origin, record signature/hash/size and perform installation/core workflow with **that exact artifact**. Debug and release signatures differ; never uninstall an existing installation with pending evidence to work around this.
3. Manual GPS fix/accuracy, real FCM delivery/navigation, physical airplane-mode + restart recovery, and release-device interrupted uploads/replay.
4. Actual 2 GB physical performance, full-disk/power-loss durability and a real over-24-hour offline interval remain unverified. Controlled fault tests do not prove every physical failure mode.
5. Android Settings Force stop suspends work until user interaction/reopening. WorkManager cannot bypass this and scheduling is not immediate.
6. Device clocks are untrusted. Stored phone/server times and flags do not prove actual inspection time or detect every incorrectly backdated clock.
7. Runtime audit mutations are denied; privileged database owners remain outside the application privilege boundary.
8. Variant remains **UNASSIGNED**. Stretch maps, biometrics, byte-range resume and per-engineer overdue dashboards are not claimed.

See [MANUAL_TESTING.md](../MANUAL_TESTING.md) for A–R steps, [requirements](REQUIREMENTS.md), [assumptions](../ASSUMPTIONS.md), and [deployment preparation](../deploy/README.md). Findings and checks above apply only to the indicated artifacts/environments.
