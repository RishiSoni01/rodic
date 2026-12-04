# Known limitations - draft evaluation package

- **Submission blocker:** no authorized public HTTPS host/domain, hosted reviewer credentials or availability period has been supplied. No release submission APK has been issued or verified. The local debug APK is for author testing only.
- Firebase is configured for `rodic-site-inspection`; the user confirmed real notification delivery and navigation on the earlier debug build. The hosted release still needs verification.
- The user demonstrated successful GPS capture and stored GPS was verified. Some offline attempts returned no fix. All-environment/offline satellite reception is not certified; a truthful unavailable-GPS reason is supported.
- The user confirmed airplane-mode/restart/background recovery on debug v1.0.1. This is separate from exact release verification. Force-stop recovery requires reopening; no execution while force-stopped is claimed.
- Android Settings Force stop blocks execution until the user reopens/interacts with the app. Scheduling can be delayed by Android/OEM battery restrictions.
- The Moto G34 test phone has approximately 8 GB RAM. Earlier 2 GB emulator testing does not prove performance on a physical 2 GB phone.
- Controlled low-storage/interrupted-write tests passed. Full-disk and sudden power-loss resilience across physical devices, and backup/restore, are not certified.
- First login and assignment download need internet. Uninstalling, clearing storage or changing environments can destroy or strand local evidence; never use those as automatic recovery steps.
- Release and debug signatures differ. Updates retain data only with the matching package/signing identity; validate the release on a fresh device/profile rather than removing pending debug data.
- Phone/server timestamps and anomaly flags are recorded, but phone time cannot prove when an offline inspection actually occurred.
- Runtime users cannot edit/delete audit rows. A privileged database owner remains outside that protection; immutable external audit archival is not implemented.
- Base conflict policy: first valid committed decision per submission round wins; stale or competing attempts retain evidence as conflicts. Variant D is active: original plus two resubmissions; third rejection permanently closes the RFI.
- No offline maps, biometric unlock, byte-range upload resume or per-engineer overdue dashboard is claimed. An interrupted individual photo restarts; completed photos are reused safely.
- Lint reports zero errors and 17 warnings. A comprehensive accessibility/security review and completely uncached build on a second machine have not been performed.

- Latest debug artifact v1.0.3 has been built and verified (APK signature, Android unit test and lint). The PDF is still the earlier v1.0.1 draft; refresh it after hosting/release setup. See `docs/VERIFICATION.md` for the recorded results.
