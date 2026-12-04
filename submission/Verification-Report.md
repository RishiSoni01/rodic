# Remaining-test results - 4 December 2026

## Outcome

**Three reproduced application defects fixed. All 23 backend tests pass.** No physical phone, ADB connection or emulator was used in this pass. Automated checks and browser form mutations used a separate disposable PostgreSQL instance on port15433 and temporary evidence directories. Existing user inspections, photos, audit records and pending phone work were not modified by testing. The local backend and portal were updated without resetting data. Final HTTP health and served-asset checks passed. Temporary test servers and the disposable database container were stopped/removed afterward.

## Failures reproduced and corrected

1. **False conflict after unchanged assignment save.** Saving the same engineer set (including reordered selections) previously incremented assignment_version and queued duplicate assignment notifications. An offline inspection could then conflict despite no actual assignment change. The server now treats an unchanged set as a no-op under the existing row lock. The new regression checks version, audit count, notification count and successful offline finalization. Actual changed assignments still produce conflicts.
2. **Photo events omitted from request audit view.** The database recorded photo uploads, but `/rfis/{id}/history` omitted those events. It now includes contractor and inspection photo events for that RFI. A new test verifies a conflict preserves readable photo bytes and exposes the photo event with its actor. Audit mutation restrictions remain intact.
3. **Displayed RFI number could not be searched.** Browser search for `0042` or `RFI-0042` returned no rows although `42` worked. Portal and Android filters now include the displayed padded RFI label and trim surrounding spaces. Browser recheck passed for `0042` and ` RFI-0042 `. Android build/lint passed; the updated Android search was not exercised on a phone or emulator.

The standard Compose test profile also previously pointed to the ordinary application database. It now depends on a separate `test-db` service with temporary PostgreSQL storage, preventing future test fixtures from entering the evaluation database. Compose configuration validation passed; this pass executed the backend suite against a separately started disposable PostgreSQL container, not through the changed Compose profile.

## Automated checks actually executed

| Check | Result |
|---|---|
| Initial expanded backend suite | 23 tests; two failures reproduced: unchanged assignments and missing photo audit history |
| Final backend suite / package | **23 passed**, zero failures/errors/skips: Integration14, HTTP4, Policy2, Notifications3 |
| Complete reject → correct → resubmit → approve | Passed; previous reason/history retained; old-round competing attempt conflicts |
| Simultaneous approval/rejection by different engineers | Passed; exactly one accepted result, one retained conflict, stable retries |
| Contractor edit with actual uploaded conflict photo | Passed; changed request remains protected and evidence bytes remain readable |
| Interrupted multipart TCP upload and retry | Passed; incomplete upload not acknowledged; retry/finalize idempotent |
| Missing/corrupt evidence repair | Passed; cannot finalize corrupt file; same photo UUID repaired by retry |
| Authorization and audit protection | Passed; unassigned engineer cannot read history/photos, inspect, finalize another engineer's operation or assign; photo access rejects unauthenticated/unassigned requests; audit UPDATE/DELETE/TRUNCATE denied |
| Overdue and honest-time behavior | Passed; SQL overdue list, decided-item exclusion, late/future-clock flags, stable original receipt on replay; boundary unit tests included |
| Firebase configuration helper | **3 passed**; no live push sent by this test environment |
| Android debug build / JVM tests / lint | Passed; **1 JVM test**, **0 lint errors / 17 warnings** |
| Portal TypeScript / production build | Passed |
| Compose test-profile configuration | Passed `config --quiet` |
| Refreshed debug APK signing | `apksigner verify` passed |

Evidence: [before fixes](../docs/verification/remaining-before.txt), [after fixes](../docs/verification/remaining-after.txt), [Android](../docs/verification/remaining-android.txt), [portal](../docs/verification/remaining-portal.txt), [Firebase helper](../docs/verification/remaining-firebase-helper.txt), [APK signature](../docs/verification/remaining-debug-signature.txt).

## Browser checks actually executed

Used isolated portal `localhost:3001`, API `localhost:18080`, synthetic test records only. At 390×844 viewport: login, accessible navigation/sign-out controls, dialog form, invalid chainage error and retained input, correction/save with Enter, and Escape dismissal passed. The corrected draft appeared in the request table. At default viewport: an accepted inspection displayed its GPS-unavailable reason, receive/finalization times and future-clock flag; sign-out passed. Padded/full RFI search passed after the fix. This was focused usability validation, not a comprehensive screen-reader audit or every device/browser combination. A temporary proxy process exited once, causing a fetch error; restarting that test helper restored the same detail view without application changes.

## Latest APK

- `artifacts/rodic-demo.apk`: **debug v1.0.2**, code3, package `com.rodic.site`, Android8/API26 minimum.
- Build date: **4 December 2026**. Size: **20,105,245 bytes**.
- SHA-256: `09fdc0b04dea6f381afa5f231d9ab437735c84587467eaa1223a83542a781830`.
- Uses the existing debug signing identity; install as an update over the matching debug installation. Never uninstall/clear data to bypass a signature mismatch.
- No installation was performed in this pass. The hosted release APK has not been issued. The reviewer PDF remains the earlier v1.0.1 **draft** and must be refreshed with the hosted release details before submission.

## User-performed phone evidence - separate from this automated run

On the Moto G34 (Android15, approximately8GB), the user's screenshots and confirmations establish online login, camera capture, successful GPS fixes, accepted three-photo uploads and repeated sync for RFI-0009. The user explicitly confirmed offline save/restart/network restoration synchronized RFI-0021 before reopening the app. The user also confirmed real assignment push delivery and correct notification navigation. The force-stop test's accepted three-photo result is visible; exact force-stop procedure and final repeated-sync comparison have not been separately confirmed in text. These observations apply to the previously installed v1.0.1 debug build, not v1.0.2 or a release-signed artifact.

Earlier controlled Android instrumentation covered Room persistence, low-space rejection and interrupted-file installation; see [earlier evidence](../docs/verification/verification-2026-12-03.md). Those tests were not rerun here. Permission denial, actual offline GPS reception, disk exhaustion/power loss and OEM behavior cannot be certified by the backend suite. No new physical-device pass is claimed.

## Remaining submission blockers / limitations

- Public HTTPS host/domain, authorized deployment access and evaluation period are still required.
- Build a release against the verified hosted origin, issue isolated reviewer credentials, and verify that **exact release APK** with hosted services. Debug testing does not prove release readiness.
- Backup/restore, actual2GB physical performance, abrupt power-loss/full-disk resilience, a real24-hour offline duration and all Android permission/OEM cases remain unverified. Exact time boundaries and controlled storage failures have automated coverage only.
- Android Settings Force stop requires user interaction/reopening; it cannot be bypassed by WorkManager.
- Variant **UNASSIGNED**. No A-D rule or optional map/biometric/byte-range-resume feature was activated.
- Passing checks do not establish that the product is bug-free or guarantee Rodic acceptance.
