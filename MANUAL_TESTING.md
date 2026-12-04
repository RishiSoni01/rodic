# Manual testing - Rodic Site Inspection

This guide describes the implemented workflow. The public evaluation service and signed release APK have not yet been issued. Do not submit this draft package to Rodic until those items and the exact release walkthrough are verified.

## Setup

For local author testing: run `docker compose -f compose.yaml -f compose.firebase.yaml up -d --build`, open http://localhost:3000, and use accounts `contractor`, `engineer`, `engineer2`, `admin` with password `RodicDemo!2026`. On a phone use your computer's current LAN API address on the same trusted Wi-Fi. Public reviewer URLs and credentials must be issued separately after deployment.

The latest development APK is `artifacts/rodic-demo.apk` (version 1.0.3). It is debug signed and is not the externally hosted submission APK. Updates require the same signing key. Do not uninstall or clear data when an update reports an incompatible signature.

## Panel checklist

Download RFI -> airplane mode -> exactly three photos -> GPS or truthful unavailable reason -> decision -> Review & save inspection -> Save on this phone -> dismiss/restart -> unlock -> restore network -> verify one inspection and three photos -> repeat sync -> unchanged IDs and counts.

## A. Contractor request and submission

**Prerequisites:** Internet and the contractor account.

**Actions:**

1. Sign in to the portal.
2. Choose New request.
3. Enter Package 02, chainage from 12300 and to 12550, layer WMM and a work description.
4. Choose Save draft.
5. Find the RFI, choose View, add a small JPEG/PNG with Add photo, reopen View and choose Submit for inspection.
6. Record the RFI number.

**Expected:** The range displays 12+300-12+550. Status becomes Submitted. Contractor photos remain visible. Audit history records changes.

**Failure signs:** Missing photo, wrong chainage, no Submitted status or lost form input after validation.

**Safe cleanup:** Keep this labeled test RFI for the following checks; do not delete records.

## B. Administrator assignment

**Prerequisites:** A submitted RFI and the admin account.

**Actions:**

1. Sign out of the contractor portal.
2. Sign in as admin.
3. Choose View on the test RFI, select engineer and engineer2 under Assigned engineers, then Save assignment.

**Expected:** Assignments are saved. The next engineer sync discovers the request even if push is unavailable.

**Failure signs:** An unassigned engineer sees the RFI, or assigned engineers cannot download it.

**Safe cleanup:** Use a fresh RFI for each later decision test; assignment changes can invalidate offline work.

## C. Engineer login and download

**Prerequisites:** Installed APK, internet and the engineer account. Use the supplied public endpoint for the release evaluation.

**Actions:**

1. Open Rodic Site Inspection.
2. Sign in as engineer.
3. Tap Sync now.
4. Find the RFI using Search package, layer or RFI.
5. Wait for details and any contractor photos to download.
6. Confirm Details available offline.
7. Do not open the inspection screen online before the contractor-edit conflict test.

**Expected:** Assigned RFIs appear. Downloaded details and attachments remain available after disconnecting; remote-only photos are labeled as not downloaded.

**Failure signs:** An empty list after successful assignment/sync, missing downloaded details, or another account's data.

**Safe cleanup:** Do not clear application storage or change the pinned server environment.

## D. Airplane mode and three camera photos

**Prerequisites:** Complete C with an undecided RFI; allow camera access. This step disconnects wireless ADB.

**Actions:**

1. Enable airplane mode and check Wi-Fi/mobile data are off.
2. Open the downloaded RFI.
3. Use Take photo and Capture photo exactly three times.
4. Enter notes.
5. Tap Capture GPS; record the fix or enter a truthful Reason GPS is unavailable.
6. Select Approved, or Rejected with a reason.
7. Tap Review & save inspection, review the photo count, then Save on this phone.

**Expected:** Exactly three photos are reported saved. The sync centre shows Saved locally / waiting to sync. The inspection remains usable without internet.

**Failure signs:** The app requires a network to save, crashes, shows fewer than three photos, or claims server acceptance while offline.

**Safe cleanup:** Retain the pending inspection. Do not uninstall, clear storage or sign out to repair it.

## E. GPS and denied permissions

**Prerequisites:** A fresh undecided RFI. Location enabled; a window or outdoor location may be needed for a satellite fix.

**Actions:**

1. Tap Capture GPS and allow location access.
2. Check coordinates and accuracy appear.
3. On a separate test request, deny location permission and try again.
4. If no fix is available, enter a truthful unavailable-GPS reason and save.

**Expected:** A successful fix includes coordinates, accuracy and capture time. Permission denial or no fix produces a useful explanation; the base workflow permits a documented unavailable-GPS reason.

**Failure signs:** Invented coordinates, silently reused old measurements, a crash, or acceptance without GPS or a reason.

**Safe cleanup:** Restore the permission preference you want. Do not mock GPS on a personal phone.

## F. Offline reopening

**Prerequisites:** An inspection saved by D, still in airplane mode.

**Actions:**

1. Dismiss Rodic from Recents and reopen it while offline.
2. Open Sync & history and locate the saved inspection.

**Expected:** The same saved inspection, decision and three-photo count remain. Merely reopening does not create another inspection.

**Failure signs:** Missing evidence, reset pending count or a repeated-save requirement.

**Safe cleanup:** Keep the inspection pending for the restart test.

## G. Restart and background synchronization

**Prerequisites:** Saved pending inspection, still offline. Know the phone unlock PIN.

**Actions:**

1. Restart the phone.
2. Unlock it, turn airplane mode off and restore internet.
3. Initially leave Rodic closed.
4. Refresh the portal periodically and allow Android background scheduling; it may take several minutes.
5. Record whether synchronization occurred before opening the app.
6. If not, record the delay, then open Rodic and tap Sync now as a separate recovery step.

**Expected:** Eventually the portal shows one accepted inspection with three complete photos. Evidence survives restart. Background success and manual recovery are recorded separately.

**Failure signs:** Missing evidence, duplicate records, or a false immediate-execution claim. No immediate upload alone does not prove data loss.

**Safe cleanup:** Restore normal networking. Keep the RFI and record the observed scheduling delay.

## H. True force-stop

**Prerequisites:** A different fresh RFI saved offline with three photos.

**Actions:**

1. Open Android Settings, Apps, Rodic Site Inspection, Force stop.
2. Restore internet.
3. Android is allowed to prevent execution while the package is stopped.
4. Reopen Rodic, tap Sync now, and inspect the portal result.

**Expected:** After reopening, the same inspection synchronizes with three photos and no duplicate effects.

**Failure signs:** Lost pending work or duplicate inspections after reopening. Lack of upload while force-stopped is an Android platform restriction, not a promised supported behavior.

**Safe cleanup:** Leave the app reopened. Do not use Clear storage or uninstall.

## I. Interrupted upload

**Prerequisites:** A fresh inspection with three photos; access to network controls.

**Actions:**

1. Restore internet and start synchronization, then disable Wi-Fi/mobile data while photos are still uploading.
2. Restore connectivity and tap Sync now if needed.
3. If all uploads finished before interruption, mark this attempt inconclusive and repeat with a fresh RFI; do not claim interruption was tested.

**Expected:** Completed photos are acknowledged, incomplete files retry, and acceptance occurs only after all evidence is present.

**Failure signs:** Permanent missing evidence, a second photo/inspection, or acceptance with an incomplete photo set.

**Safe cleanup:** Restore networking. Keep original photo and inspection IDs; never create replacements to repair retries.

## J. Duplicate and integrity verification

**Prerequisites:** A synchronized test RFI; contractor or admin portal access.

**Actions:**

1. Choose View and inspect Inspection evidence.
2. Confirm one ACCEPTED attempt for the tested submission, three attached photos and readable full images.
3. Record Inspection ID and Received time.
4. Tap Sync now repeatedly on the phone and refresh the portal.

**Expected:** The same inspection UUID, first receive time and three photos remain. Separate deliberate competing attempts are preserved as conflicts, not counted as retry duplicates.

**Failure signs:** Changed inspection ID, extra accepted attempts, extra photos, corrupt images or changing first receipt on retry.

**Safe cleanup:** Keep IDs and screenshots/notes for the panel. Administrators may run the optional SQL appendix.

## K. Contractor edit during offline work

**Prerequisites:** Fresh Submitted RFI downloaded by engineer. Do not open its inspection screen online first.

**Actions:**

1. Disconnect the engineer.
2. In the contractor portal, edit the RFI description or chainage and save.
3. On the offline phone inspect the downloaded version, add evidence and save.
4. Restore network and sync.

**Expected:** The outdated attempt becomes CONFLICT with evidence retained. It cannot approve the new revision. The message identifies revision/round/assignment differences; reinspection uses current content.

**Failure signs:** Silent approval of edited work, lost photos, or a losing decision shown as accepted.

**Safe cleanup:** Sync current assignments and explicitly reinspect the current revision to resolve.

## L. Competing engineers

**Prerequisites:** Two phones or separate Android profiles, engineer and engineer2, assigned to a fresh RFI.

**Actions:**

1. Download the same revision on both.
2. Disconnect both, capture independent decisions, then reconnect engineer and let its decision commit.
3. Reconnect engineer2 and sync.

**Expected:** Under the base policy the first valid committed decision wins. The other attempt is preserved as a conflict. Phone timestamps do not choose the winner.

**Failure signs:** Two accepted decisions for one round or a later approval/rejection silently overwriting the first.

**Safe cleanup:** Use separate fresh requests for repeated trials. The first committed decision wins for a round.

## M. Rejection and resubmission

**Prerequisites:** An RFI rejected with a meaningful reason.

**Actions:**

1. In the contractor portal choose View, confirm both notes and Decision reason, then Correct request.
2. Save the correction, reopen the RFI and Submit for inspection.
3. Sync the engineer and inspect the new round.

**Expected:** Correction produces Draft; resubmission produces Submitted with a new round. Earlier rejection and audit history remain accessible.

**Failure signs:** Lost rejection reason/history, no new round, or a stale old-round decision overriding the new submission.

**Safe cleanup:** Keep the history; no database reset is needed.

## N. Overdue and timestamp flags

**Prerequisites:** Seeded overdue RFI; an optional disposable test device for clock changes.

**Actions:**

1. Check the portal's Overdue filter.
2. Verify a Submitted RFI older than 48 hours is overdue and a decided RFI is not.
3. For real late-sync verification, leave a test inspection offline over 24 hours.
4. For a clock anomaly use a dedicated device set over 5 minutes ahead, then inspect and sync.
5. Do not alter a personal phone clock just to simulate elapsed offline time.

**Expected:** Phone and server times are visible; late receipt/finalization and future-phone-time conditions are flagged. Long offline periods alone are not proof of tampering.

**Failure signs:** Changed first receipt on retry, absent applicable flags, or claims that device time proves the true inspection time.

**Safe cleanup:** Restore automatic time on the dedicated device. Automated boundary tests cover exact deadlines; do not call them a completed 24-hour physical test.

## O. Storage and failed saves

**Prerequisites:** A disposable test device/profile or the existing automated PhotoSafetyTest.

**Actions:**

1. Use the automated low-space and interrupted-file-installation tests as the safe default.
2. On an already low-storage spare device, attempt one new photo and inspect the warning.
3. Do not intentionally fill your personal phone or delete existing evidence.

**Expected:** A failed new save is reported clearly; previously saved inspections/photos remain. The low-space and I/O fault tests exercise controlled failures.

**Failure signs:** Deletion of pending evidence, a false Saved message, or a crash that loses previously committed records.

**Safe cleanup:** Remove only test-created disposable files. Simulated faults do not prove full-disk behavior on every physical device.

## P. Real Firebase notification

**Prerequisites:** Firebase-configured APK, matching backend project, internet, Google Play services and notification permission.

**Actions:**

1. Open Rodic as engineer and tap Sync now to register the device.
2. Put the app in the background without force-stopping it.
3. In the admin portal assign a fresh RFI to engineer.
4. Allow the 30-second dispatcher interval and delivery time.
5. Tap New RFI assigned.

**Expected:** A system notification arrives and opens the correct assigned RFI. Normal pull sync still discovers assignments if push is unavailable.

**Failure signs:** No notification after checking setup/permissions, wrong RFI opened, or claims that a toast/fake sender proves real FCM delivery.

**Safe cleanup:** Keep notifications enabled for evaluation. Never share or include the service-account key in this guide.

## Q. Permissions and audit

**Prerequisites:** Contractor, engineer and admin accounts; optional administrator terminal access.

**Actions:**

1. Confirm contractor only sees owned requests, engineer only assigned work, and admin controls assignments.
2. Check Audit history after edits and decisions.
3. Confirm no audit edit/delete action exists.
4. Use existing automated HTTP/authorization and audit-mutation tests for direct API/database checks.

**Expected:** Unauthorized actions are rejected. Audit entries identify actor, before/after values and server time, including Inspected then the final decision.

**Failure signs:** Access to another account's evidence, client-selected actor identity, or successful application-role audit modification.

**Safe cleanup:** Do not attempt destructive audit operations against the live evaluation database; use the isolated test database.

## R. Narrow-screen and keyboard portal

**Prerequisites:** Desktop browser and a narrow browser window/phone.

**Actions:**

1. Use Tab/Shift+Tab and Enter to sign in, search, open View and edit a draft.
2. Check dialogs keep keyboard focus and Escape closes them.
3. On a narrow screen verify request filters, Sign out, forms, photo previews and horizontal table scrolling remain usable.
4. Submit an invalid chainage range and confirm correction is possible.

**Expected:** Visible focus, reachable controls, readable status labels and retained input with useful validation errors.

**Failure signs:** Hidden sign-out/navigation, trapped controls, inaccessible errors or lost data after a failed save.

**Safe cleanup:** Cancel unfinished drafts or label them clearly as evaluation records.

## Optional administrator SQL check

Copy the Inspection ID from portal View -> Inspection evidence. Replace `YOUR_INSPECTION_UUID` below with that exact UUID. Run from the repository root against the matching database; do not confuse local and hosted environments.

```sh
docker compose exec -T db psql -U postgres -d rodic \
  -v inspection_id=YOUR_INSPECTION_UUID < scripts/verify-inspection.sql
```

For the hosted deployment, add `--env-file /absolute/private/evaluation.env -f deploy/compose.yaml` after `docker compose`. Expected: inspection_count=1, photo_count=3, unique_photo_count=3 and accepted_in_round=1. For the simple three-photo scenario attempts_in_round=1; competing-engineer tests may also contain retained CONFLICT attempts. Open all three images in the portal; row counts alone do not prove file integrity.

## Record your results

For each test record date, APK version/checksum, device/Android version, RFI and inspection ID, PASS/FAIL/INCONCLUSIVE, expected versus observed result, and any recovery action. Do not record private credentials or unnecessary location coordinates. Variant D is active: three submissions total, including the original; rejection on submission 3 permanently closes the RFI.
