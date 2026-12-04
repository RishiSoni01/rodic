#!/usr/bin/env python3
"""Generate the reviewer PDF and manual checklist from the same verified screen instructions."""
from pathlib import Path
from xml.sax.saxutils import escape
import json
from reportlab.lib import colors
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont

FONT_DIR = Path("/usr/share/fonts/truetype/liberation")
pdfmetrics.registerFont(TTFont("RodicSans", str(FONT_DIR / "LiberationSans-Regular.ttf")))
pdfmetrics.registerFont(TTFont("RodicSans-Bold", str(FONT_DIR / "LiberationSans-Bold.ttf")))
pdfmetrics.registerFontFamily("RodicSans", normal="RodicSans", bold="RodicSans-Bold")
from reportlab.lib.styles import getSampleStyleSheet, ParagraphStyle
from reportlab.platypus import SimpleDocTemplate, Paragraph, Spacer, Table, TableStyle, PageBreak, KeepTogether

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "submission"
STATUS = json.loads((OUT / "build-status.json").read_text())

# Each entry: title, prerequisites, actions, expected result, failure, safe cleanup.
TESTS = [
("A. Contractor request and submission", "Internet and the contractor account.",
 "Sign in to the portal. Choose New request. Enter Package 02, chainage from 12300 and to 12550, layer WMM and a work description. Choose Save draft. Find the RFI, choose View, add a small JPEG/PNG with Add photo, reopen View and choose Submit for inspection. Record the RFI number.",
 "The range displays 12+300-12+550. Status becomes Submitted. Contractor photos remain visible. Audit history records changes.",
 "Missing photo, wrong chainage, no Submitted status or lost form input after validation.", "Keep this labeled test RFI for the following checks; do not delete records."),
("B. Administrator assignment", "A submitted RFI and the admin account.",
 "Sign out of the contractor portal. Sign in as admin. Choose View on the test RFI, select engineer and engineer2 under Assigned engineers, then Save assignment.",
 "Assignments are saved. The next engineer sync discovers the request even if push is unavailable.",
 "An unassigned engineer sees the RFI, or assigned engineers cannot download it.", "Use a fresh RFI for each later decision test; assignment changes can invalidate offline work."),
("C. Engineer login and download", "Installed APK, internet and the engineer account. Use the supplied public endpoint for the release evaluation.",
 "Open Rodic Site Inspection. Sign in as engineer. Tap Sync now. Find the RFI using Search package, layer or RFI. Wait for details and any contractor photos to download. Confirm Details available offline. Do not open the inspection screen online before the contractor-edit conflict test.",
 "Assigned RFIs appear. Downloaded details and attachments remain available after disconnecting; remote-only photos are labeled as not downloaded.",
 "An empty list after successful assignment/sync, missing downloaded details, or another account's data.", "Do not clear application storage or change the pinned server environment."),
("D. Airplane mode and three camera photos", "Complete C with an undecided RFI; allow camera access. This step disconnects wireless ADB.",
 "Enable airplane mode and check Wi-Fi/mobile data are off. Open the downloaded RFI. Use Take photo and Capture photo exactly three times. Enter notes. Tap Capture GPS; record the fix or enter a truthful Reason GPS is unavailable. Select Approved, or Rejected with a reason. Tap Review & save inspection, review the photo count, then Save on this phone.",
 "Exactly three photos are reported saved. The sync centre shows Saved locally / waiting to sync. The inspection remains usable without internet.",
 "The app requires a network to save, crashes, shows fewer than three photos, or claims server acceptance while offline.", "Retain the pending inspection. Do not uninstall, clear storage or sign out to repair it."),
("E. GPS and denied permissions", "A fresh undecided RFI. Location enabled; a window or outdoor location may be needed for a satellite fix.",
 "Tap Capture GPS and allow location access. Check coordinates and accuracy appear. On a separate test request, deny location permission and try again. If no fix is available, enter a truthful unavailable-GPS reason and save.",
 "A successful fix includes coordinates, accuracy and capture time. Permission denial or no fix produces a useful explanation; the base workflow permits a documented unavailable-GPS reason.",
 "Invented coordinates, silently reused old measurements, a crash, or acceptance without GPS or a reason.", "Restore the permission preference you want. Do not mock GPS on a personal phone."),
("F. Offline reopening", "An inspection saved by D, still in airplane mode.",
 "Dismiss Rodic from Recents and reopen it while offline. Open Sync & history and locate the saved inspection.",
 "The same saved inspection, decision and three-photo count remain. Merely reopening does not create another inspection.",
 "Missing evidence, reset pending count or a repeated-save requirement.", "Keep the inspection pending for the restart test."),
("G. Restart and background synchronization", "Saved pending inspection, still offline. Know the phone unlock PIN.",
 "Restart the phone. Unlock it, turn airplane mode off and restore internet. Initially leave Rodic closed. Refresh the portal periodically and allow Android background scheduling; it may take several minutes. Record whether synchronization occurred before opening the app. If not, record the delay, then open Rodic and tap Sync now as a separate recovery step.",
 "Eventually the portal shows one accepted inspection with three complete photos. Evidence survives restart. Background success and manual recovery are recorded separately.",
 "Missing evidence, duplicate records, or a false immediate-execution claim. No immediate upload alone does not prove data loss.", "Restore normal networking. Keep the RFI and record the observed scheduling delay."),
("H. True force-stop", "A different fresh RFI saved offline with three photos.",
 "Open Android Settings, Apps, Rodic Site Inspection, Force stop. Restore internet. Android is allowed to prevent execution while the package is stopped. Reopen Rodic, tap Sync now, and inspect the portal result.",
 "After reopening, the same inspection synchronizes with three photos and no duplicate effects.",
 "Lost pending work or duplicate inspections after reopening. Lack of upload while force-stopped is an Android platform restriction, not a promised supported behavior.", "Leave the app reopened. Do not use Clear storage or uninstall."),
("I. Interrupted upload", "A fresh inspection with three photos; access to network controls.",
 "Restore internet and start synchronization, then disable Wi-Fi/mobile data while photos are still uploading. Restore connectivity and tap Sync now if needed. If all uploads finished before interruption, mark this attempt inconclusive and repeat with a fresh RFI; do not claim interruption was tested.",
 "Completed photos are acknowledged, incomplete files retry, and acceptance occurs only after all evidence is present.",
 "Permanent missing evidence, a second photo/inspection, or acceptance with an incomplete photo set.", "Restore networking. Keep original photo and inspection IDs; never create replacements to repair retries."),
("J. Duplicate and integrity verification", "A synchronized test RFI; contractor or admin portal access.",
 "Choose View and inspect Inspection evidence. Confirm one ACCEPTED attempt for the tested submission, three attached photos and readable full images. Record Inspection ID and Received time. Tap Sync now repeatedly on the phone and refresh the portal.",
 "The same inspection UUID, first receive time and three photos remain. Separate deliberate competing attempts are preserved as conflicts, not counted as retry duplicates.",
 "Changed inspection ID, extra accepted attempts, extra photos, corrupt images or changing first receipt on retry.", "Keep IDs and screenshots/notes for the panel. Administrators may run the optional SQL appendix."),
("K. Contractor edit during offline work", "Fresh Submitted RFI downloaded by engineer. Do not open its inspection screen online first.",
 "Disconnect the engineer. In the contractor portal, edit the RFI description or chainage and save. On the offline phone inspect the downloaded version, add evidence and save. Restore network and sync.",
 "The outdated attempt becomes CONFLICT with evidence retained. It cannot approve the new revision. The message identifies revision/round/assignment differences; reinspection uses current content.",
 "Silent approval of edited work, lost photos, or a losing decision shown as accepted.", "Sync current assignments and explicitly reinspect the current revision to resolve."),
("L. Competing engineers", "Two phones or separate Android profiles, engineer and engineer2, assigned to a fresh RFI.",
 "Download the same revision on both. Disconnect both, capture independent decisions, then reconnect engineer and let its decision commit. Reconnect engineer2 and sync.",
 "Under the base policy the first valid committed decision wins. The other attempt is preserved as a conflict. Phone timestamps do not choose the winner.",
 "Two accepted decisions for one round or a later approval/rejection silently overwriting the first.", "Use separate fresh requests for repeated trials. The first committed decision wins for a round."),
("M. Rejection and resubmission", "An RFI rejected with a meaningful reason.",
 "In the contractor portal choose View, confirm both notes and Decision reason, then Correct request. Save the correction, reopen the RFI and Submit for inspection. Sync the engineer and inspect the new round.",
 "Correction produces Draft; resubmission produces Submitted with a new round. Earlier rejection and audit history remain accessible.",
 "Lost rejection reason/history, no new round, or a stale old-round decision overriding the new submission.", "Keep the history; no database reset is needed."),
("N. Overdue and timestamp flags", "Seeded overdue RFI; an optional disposable test device for clock changes.",
 "Check the portal's Overdue filter. Verify a Submitted RFI older than 48 hours is overdue and a decided RFI is not. For real late-sync verification, leave a test inspection offline over 24 hours. For a clock anomaly use a dedicated device set over 5 minutes ahead, then inspect and sync. Do not alter a personal phone clock just to simulate elapsed offline time.",
 "Phone and server times are visible; late receipt/finalization and future-phone-time conditions are flagged. Long offline periods alone are not proof of tampering.",
 "Changed first receipt on retry, absent applicable flags, or claims that device time proves the true inspection time.", "Restore automatic time on the dedicated device. Automated boundary tests cover exact deadlines; do not call them a completed 24-hour physical test."),
("O. Storage and failed saves", "A disposable test device/profile or the existing automated PhotoSafetyTest.",
 "Use the automated low-space and interrupted-file-installation tests as the safe default. On an already low-storage spare device, attempt one new photo and inspect the warning. Do not intentionally fill your personal phone or delete existing evidence.",
 "A failed new save is reported clearly; previously saved inspections/photos remain. The low-space and I/O fault tests exercise controlled failures.",
 "Deletion of pending evidence, a false Saved message, or a crash that loses previously committed records.", "Remove only test-created disposable files. Simulated faults do not prove full-disk behavior on every physical device."),
("P. Real Firebase notification", "Firebase-configured APK, matching backend project, internet, Google Play services and notification permission.",
 "Open Rodic as engineer and tap Sync now to register the device. Put the app in the background without force-stopping it. In the admin portal assign a fresh RFI to engineer. Allow the 30-second dispatcher interval and delivery time. Tap New RFI assigned.",
 "A system notification arrives and opens the correct assigned RFI. Normal pull sync still discovers assignments if push is unavailable.",
 "No notification after checking setup/permissions, wrong RFI opened, or claims that a toast/fake sender proves real FCM delivery.", "Keep notifications enabled for evaluation. Never share or include the service-account key in this guide."),
("Q. Permissions and audit", "Contractor, engineer and admin accounts; optional administrator terminal access.",
 "Confirm contractor only sees owned requests, engineer only assigned work, and admin controls assignments. Check Audit history after edits and decisions. Confirm no audit edit/delete action exists. Use existing automated HTTP/authorization and audit-mutation tests for direct API/database checks.",
 "Unauthorized actions are rejected. Audit entries identify actor, before/after values and server time, including Inspected then the final decision.",
 "Access to another account's evidence, client-selected actor identity, or successful application-role audit modification.", "Do not attempt destructive audit operations against the live evaluation database; use the isolated test database."),
("R. Narrow-screen and keyboard portal", "Desktop browser and a narrow browser window/phone.",
 "Use Tab/Shift+Tab and Enter to sign in, search, open View and edit a draft. Check dialogs keep keyboard focus and Escape closes them. On a narrow screen verify request filters, Sign out, forms, photo previews and horizontal table scrolling remain usable. Submit an invalid chainage range and confirm correction is possible.",
 "Visible focus, reachable controls, readable status labels and retained input with useful validation errors.",
 "Hidden sign-out/navigation, trapped controls, inaccessible errors or lost data after a failed save.", "Cancel unfinished drafts or label them clearly as evaluation records."),
]

INTRO = "This guide describes the implemented workflow. The public evaluation service and signed release APK have not yet been issued. Do not submit this draft package to Rodic until those items and the exact release walkthrough are verified."
md = ["# Manual testing - Rodic Site Inspection", "", INTRO, "", "## Setup", "",
"For local author testing: run `docker compose -f compose.yaml -f compose.firebase.yaml up -d --build`, open http://localhost:3000, and use accounts `contractor`, `engineer`, `engineer2`, `admin` with password `RodicDemo!2026`. On a phone use your computer's current LAN API address on the same trusted Wi-Fi. Public reviewer URLs and credentials must be issued separately after deployment.", "",
"The latest development APK is `artifacts/rodic-demo.apk` (version 1.0.3). It is debug signed and is not the externally hosted submission APK. Updates require the same signing key. Do not uninstall or clear data when an update reports an incompatible signature.", "",
"## Panel checklist", "", "Download RFI -> airplane mode -> exactly three photos -> GPS or truthful unavailable reason -> decision -> Review & save inspection -> Save on this phone -> dismiss/restart -> unlock -> restore network -> verify one inspection and three photos -> repeat sync -> unchanged IDs and counts.", ""]
for title, pre, steps, expected, failure, cleanup in TESTS:
    md.extend(["## " + title, "", "**Prerequisites:** " + pre, "", "**Actions:**\n\n" + "\n".join(f"{n}. {step.rstrip('.')}." for n, step in enumerate(steps.split(". "), 1)), "", "**Expected:** " + expected, "", "**Failure signs:** " + failure, "", "**Safe cleanup:** " + cleanup, ""])
md.extend(["## Optional administrator SQL check", "", "Copy the Inspection ID from portal View -> Inspection evidence. Replace `YOUR_INSPECTION_UUID` below with that exact UUID. Run from the repository root against the matching database; do not confuse local and hosted environments.", "", "```sh", "docker compose exec -T db psql -U postgres -d rodic \\", "  -v inspection_id=YOUR_INSPECTION_UUID < scripts/verify-inspection.sql", "```", "", "For the hosted deployment, add `--env-file /absolute/private/evaluation.env -f deploy/compose.yaml` after `docker compose`. Expected: inspection_count=1, photo_count=3, unique_photo_count=3 and accepted_in_round=1. For the simple three-photo scenario attempts_in_round=1; competing-engineer tests may also contain retained CONFLICT attempts. Open all three images in the portal; row counts alone do not prove file integrity.", "", "## Record your results", "", "For each test record date, APK version/checksum, device/Android version, RFI and inspection ID, PASS/FAIL/INCONCLUSIVE, expected versus observed result, and any recovery action. Do not record private credentials or unnecessary location coordinates. Variant D is active: three submissions total, including the original; rejection on submission 3 permanently closes the RFI."])
(ROOT / "MANUAL_TESTING.md").write_text("\n".join(md) + "\n")

styles = getSampleStyleSheet()
styles.add(ParagraphStyle(name="BodyRodic", fontName="RodicSans", fontSize=10, leading=14, spaceAfter=7, textColor=colors.HexColor("#25313c")))
styles.add(ParagraphStyle(name="TitleRodic", fontName="RodicSans-Bold", fontSize=26, leading=31, spaceAfter=14, textColor=colors.HexColor("#25313c")))
styles.add(ParagraphStyle(name="SectionRodic", fontName="RodicSans-Bold", fontSize=13, leading=17, spaceBefore=10, spaceAfter=8, textColor=colors.HexColor("#a94f08")))
styles.add(ParagraphStyle(name="SmallRodic", fontName="RodicSans", fontSize=8.5, leading=12, spaceAfter=6, textColor=colors.HexColor("#58636d")))
def para(value, style="BodyRodic"): return Paragraph(escape(value), styles[style])
def label(name, value): return Paragraph("<b>"+escape(name)+"</b> "+escape(value), styles["BodyRodic"])
def page(canvas, doc):
    canvas.saveState()
    canvas.setStrokeColor(colors.HexColor("#d87b2c")); canvas.setLineWidth(2); canvas.line(42,805,553,805)
    canvas.setFont("RodicSans",8);canvas.setFillColor(colors.HexColor("#58636d"))
    canvas.drawString(42,28,"RODIC | SITE INSPECTION | DRAFT - HOSTED RELEASE PENDING")
    canvas.drawRightString(553,28,str(doc.page));canvas.restoreState()

story=[]
from reportlab.platypus import Image
story += [Image(str(ROOT/"assets/rodic.jpeg"),width=108,height=108,hAlign="LEFT"),para("Site Inspection\nEvaluation Guide".replace('\n',' '),"TitleRodic"),para("Version 1.0.3 preparation | Variant D","SmallRodic")]
notice=Table([[para("DRAFT - NOT READY FOR EXTERNAL SUBMISSION", "SectionRodic")],[para(INTRO)]],colWidths=[487])
notice.setStyle(TableStyle([("BACKGROUND",(0,0),(-1,-1),colors.HexColor("#fff1e5")),("BOX",(0,0),(-1,-1),0.6,colors.HexColor("#d87b2c")),("LEFTPADDING",(0,0),(-1,-1),12),("RIGHTPADDING",(0,0),(-1,-1),12)]))
story += [notice,Spacer(1,16),para("Start here","SectionRodic"),para("1. Obtain the signed release APK, verified public portal URL and reviewer credentials from the submitter. These have not yet been issued in this draft."),para("2. On Android 8 or later, open the APK and allow installation from that specific file source if Android asks. Restore that setting afterward if desired. Android Studio and USB debugging are not needed for reviewers."),para("3. Sign in once while online, tap Sync now and wait for assigned RFIs and reference photos to download. Allow camera, location and notifications when requested."),para("4. Use the panel checklist on the next page. First login needs internet; downloaded inspections can be completed offline."),para("Reviewer roles","SectionRodic")]
rows=[[para("Account","SmallRodic"),para("Purpose","SmallRodic")]]
for name,role in [("contractor","Create, submit and correct RFIs"),("engineer","First engineer / normal inspection"),("engineer2","Second engineer / conflict scenario"),("admin","Assignments and operational review")]:rows.append([para(name),para(role)])
t=Table(rows,colWidths=[130,357]);t.setStyle(TableStyle([("BACKGROUND",(0,0),(-1,0),colors.HexColor("#f1f4f5")),("VALIGN",(0,0),(-1,-1),"TOP"),("LINEBELOW",(0,0),(-1,-1),0.3,colors.HexColor("#d9dfe3"))]));story.append(t)
story += [para("Public URLs, evaluation password and availability end date: not yet issued. The local development password is not the hosted reviewer credential.","SmallRodic"),PageBreak(),para("Panel acceptance walkthrough","TitleRodic")]
for step in ["Download an assigned, undecided RFI while online.","Enable airplane mode; check Wi-Fi and mobile data are off.","Open the RFI. Capture exactly three photos, GPS or a truthful unavailable-GPS reason, notes and a decision.","Choose Review & save inspection, then Save on this phone. Confirm pending work in Sync & history.","Dismiss the app and restart the phone. Unlock it, restore internet and allow background scheduling.","In the portal, View the RFI. Verify one ACCEPTED inspection for that round and three complete photos. Record the Inspection ID and first Received time.","Tap Sync now repeatedly. Refresh the portal. IDs, receipt and photo counts must remain unchanged."]:
    story.append(para(step))
story += [para("Variant D - resubmission limit","SectionRodic"),para("An RFI permits three submissions total: the original submission and at most two resubmissions. After a rejection on submission 1 or 2, the contractor may correct and resubmit. If submission 3 is rejected, the server closes the RFI permanently. Approval remains possible on any submission. A closed RFI cannot be edited, reassigned or submitted again. Verify the Closed status and the audit entry in the portal."),para("Important platform and update rules","SectionRodic"),para("Settings -> Force stop is a separate test: Android can block background execution until the app is reopened. After reopening, pending evidence must recover without duplication. WorkManager does not promise immediate execution."),para("Do not uninstall or clear storage with pending evidence. Later release updates need the same signing identity and a higher version code. The existing debug APK cannot be replaced in-place by a differently signed release APK; use a fresh reviewer device/profile for release validation."),para("Base conflict and time rules","SectionRodic"),para("The first valid committed decision wins within a submission round. Changed content, assignments or rounds preserve the losing evidence as a conflict. Variant D closes an RFI following rejection on submission 3. Submitted requests become overdue after 48 hours. Device time is untrusted; the app records server receipt/finalization and flags long delays or a phone clock substantially ahead of receipt."),PageBreak()]
for index,(title, pre, steps, expected, failure, cleanup) in enumerate(TESTS):
    block = [para(title,"SectionRodic"),label("Prepare:",pre)]
    block.extend(para(f"{n}. {step.rstrip('.')}.") for n, step in enumerate(steps.split(". "), 1))
    block.extend([label("Pass:",expected),label("Watch for:",failure),label("Afterward:",cleanup)])
    story.append(KeepTogether(block))
story += [PageBreak(),para("Troubleshooting and evidence","TitleRodic")]
for title,text in [
 ("Cannot sign in","Verify the supplied HTTPS service and credentials using the portal. First login cannot work offline. Do not change a pinned installation to another server or clear its data to resolve an outage."),
 ("Pending or attention state","Check internet, then Sync now. Use Refresh sign-in after a password change; retained inspections remain on the phone. Retry saved upload is available for attention states. Keep the same inspection IDs."),
 ("Variant D resubmission limit","Create a fresh RFI. Reject submission 1, correct and resubmit; reject submission 2, correct and resubmit; reject submission 3. Expected: Closed status, clear reason, audit trail, no edit/reassign/resubmit path. Repeat with approval on submission 3; expected Approved status."),
 ("No GPS or camera","Check Android permissions and device availability. GPS may need a window/outdoor fix. Record a truthful unavailable-GPS reason if no fix is available; do not invent coordinates."),
 ("No push notification","Check notification permission, internet, Google Play services, matching Firebase configuration and device token registration. Allow the dispatcher interval. Pull synchronization remains authoritative."),
 ("Known verification limits","A Moto G34 Android 15 with approximately 8 GB RAM passed real camera and force-stop recovery with three photos during earlier checks. A satellite fix was not obtained. These are not evidence of 2 GB physical performance or validation of a future release-signed APK. Real FCM delivery, hosted operation and exact release acceptance remain pending."),
 ("Administrator appendix","Copy Inspection ID from View -> Inspection evidence. Run scripts/verify-inspection.sql against the matching environment with inspection_id set to that UUID. Expect one inspection, three photo rows and three distinct IDs. The exact command and all A-R tests are in MANUAL_TESTING.md."),
 ("Result sheet","Record date, APK version/checksum, device, RFI/inspection ID, PASS/FAIL/INCONCLUSIVE and observed recovery actions. Do not include private credentials or unnecessary precise coordinates.")]:
    story += [para(title,"SectionRodic"),para(text)]
doc=SimpleDocTemplate(str(OUT/"Rodic-Evaluation-Guide.pdf"),pagesize=(595.28,841.89),leftMargin=48,rightMargin=48,topMargin=52,bottomMargin=48,title="Rodic Site Inspection - Evaluation Guide",author="Site Inspection Project")
doc.build(story,onFirstPage=page,onLaterPages=page)
print("Manual checklist and draft reviewer PDF generated.")
