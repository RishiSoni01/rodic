# Requirements and evidence

Variant D is active. A rejection after submission 3 permanently closes the RFI; approvals remain allowed on any of the three submissions. This table distinguishes implemented behavior from device/service checks that still require external equipment or configuration. See [VERIFICATION.md](VERIFICATION.md) for executed checks, and [DEMO.md](../DEMO.md) for the panel procedure.

| Requirement | Implementation | Evidence / remaining check |
|---|---|---|
| Native offline Android app | `android/`: Kotlin, Compose, Room, CameraX, app-private photo files | Debug APK built; Room persistence and emulator recovery exercised. Real Moto G34 camera capture passed; GPS fix remains unverified. |
| Contractor requests and assignments | `portal/src`, `Api.java`: ownership, chainage, layers, photos, administrator assignment | Portal login, create, submit and audit display exercised against the API; server authorization tests. |
| Status flow and Variant D | `Api.java`, migration V3: Draft → Submitted → Inspected → decision; original submission plus two resubmissions; third rejection closes permanently | PostgreSQL lifecycle, concurrency, retry, HTTP and approval-path regression cases passed in the 23-test backend suite. |
| 48-hour overdue | `Policy.java`, server query in `Api.all()` | Boundary unit test; authoritative server submission time. Offline decisions remain overdue on the portal until accepted. |
| Durable saves and stable IDs | `Data.kt`, `MainActivity.kt`: file retention, draft, immutable manifest/outbox transaction | Instrumentation checks database reopening, photo references, account separation and duplicate local IDs. Controlled low-space and interrupted-write instrumentation passed; full-disk physical behavior remains unverified. |
| Duplicate-safe sync | `Sync.kt`, `Api.manifest/upload/finish`, database constraints | Real PostgreSQL duplicate and concurrent retry tests; three-photo emulator recovery and physical camera/force-stop recovery. Photo IDs and checksums remain stable. |
| Upload interruption | Stable individual photo upload endpoints and server acknowledgements | Missing-evidence finalization and repeated full-file upload tested. Bytes within an interrupted file restart; byte-range resume is a stretch feature. Actual truncated TCP multipart transfer and retries passed an HTTP regression test. |
| Conflict handling | RFI row lock; content revision, round and assignment version checks; retained conflicting attempt | Tests cover contractor edits and competing engineers. Base rule: first valid committed decision wins. Variant D closes the RFI after a rejection in submission 3. |
| Honest timestamps | Phone time/timezone, first receive time, finalization time, late and future-clock flags | Policy boundary tests and replay checks. Cannot establish true offline time or identify every wrong past clock. |
| Audit trail | Migration triggers, application role cannot mutate audit, transactional business changes | Integration tests reject audit UPDATE/DELETE and ensure retries do not add business-change events. Database owner remains outside the application privilege boundary. |
| Background execution | Network-constrained WorkManager, persisted outbox, startup and periodic reconciliation | Emulator reboot testing. True Android Force stop requires reopening before execution; never represented as bypassed. OEM/physical-device scheduling remains unverified. |
| Photos and storage | Resizing/orientation, persistent files, fsync/rename, low-storage checks | Synthetic JPEG retention exercised on a 2 GB emulator. Controlled photo failure tests and physical camera capture passed. Physical 2 GB memory/latency and full-storage checks still required. |
| Assignment push | Firebase Admin service, persistent dispatch queue, Android token registration and notification navigation | Configured for the matching Firebase project; dispatch/token logic tested. **Real delivery remains unverified.** Pull sync remains authoritative. |
| Rodic branding and usability | Unchanged supplied logo, orange/charcoal theme, native workflow, contractor portal | Portal interaction checked. Physical outdoor readability, accessibility audit and release icon assets remain to be reviewed. |
| One-command local runtime | `compose.yaml`, Dockerfiles, migrations, persistent volumes, health checks, demo seed | Standard `docker compose up -d --build` executed successfully; all three services healthy. Initial dependency downloads need internet. |
| Automated tests | Backend policy/integration, Android unit/instrumentation, executable emulator script | Actual results in [VERIFICATION.md](VERIFICATION.md). These tests do not replace a physical-phone demonstration. |
| Assigned variant | `Policy.java`, migration V3, portal and Android guidance | Variant D active: maximum three submissions total. Rejection on the third submission closes permanently; server guards resubmission, edits and reassignment. |
| Stretch features | Deferred | No offline map, biometric unlock, byte-range resume or per-engineer overdue dashboard claimed. |

## Explain the critical path during evaluation

1. The phone writes the resized photo to persistent files, then commits the immutable inspection manifest and its stable UUID to Room. A scheduled worker is a delivery mechanism; the outbox is the durable record.
2. `Api.manifest()` verifies authorization and fingerprints the manifest. The same UUID and payload returns the existing attempt; changed content under that UUID is rejected.
3. Each photo has its own UUID, expected size and SHA-256. `Api.upload()` installs and verifies the file before committing its metadata. Repeated delivery does not add another photo.
4. `Api.finish()` locks the RFI and attempt, requires every expected photo, and compares the inspected revision/round/assignment with current server state. It accepts one valid decision or preserves a conflict. Status transitions and audit records commit together.
5. A response lost after commit is safe: a retry reads the existing result, including the original receive time. The phone changes its local state only after acknowledgement.

For a live change, locate the policy in `Policy.java`, add a focused boundary/integration test, update the relevant UI explanation, and rerun the test. Variant C also requires replacing the SQL overdue expression in `Api.all()`; changing the helper alone would not change the portal deadline.
