# Hosted evaluation deployment

Status: **prepared, not deployed**. A public DNS hostname, authorized Linux host access and an agreed evaluation period are still required. This preserves the requested Spring Boot/PostgreSQL architecture. Sites hosting runs Cloudflare Workers and cannot directly host this JVM/database stack.

## Isolated services

`deploy/compose.yaml` uses the separate Compose project `rodic-evaluation`. PostgreSQL, API and portal have no published host ports; Caddy exposes80/443 and routes the same HTTPS origin to the portal and API. Database, evidence and certificates use persistent volumes. Local development volumes are not reset or reused. The host must have persistent disk, Docker Compose, DNS pointing to its public address and inbound80/443 available.

1. Place a filled copy of `evaluation.env.example` **outside** the checkout, mode0600. Set unique database passwords, the reviewer password, the real hostname and certificate contact email. The hostname must be a domain you control; do not use an example domain.
2. Provision the Firebase credential using `scripts/configure_firebase.py` on that host, with both input JSON files outside the repository. Only public Android configuration is written in `.runtime`; the private service-account copy is installed in the external `rodic_firebase_credentials` Docker volume with owner10001 and mode0600.
3. Start the isolated environment from the repository root:

```sh
docker compose --env-file /absolute/private/evaluation.env -f deploy/compose.yaml up -d --build
```

4. Verify HTTPS, health, login, portal/API routing, photo uploads/downloads and persistence from a device outside the server's network. Verify actual assignment push. Do not send a local-IP APK as the hosted submission.
5. Record the evaluation end date and backup owner. Back up both the PostgreSQL data and evidence volume consistently; never run `down -v` during evaluation. A backup/restore exercise is still required before relying on backups.

The reviewer accounts `contractor`, `engineer`, `engineer2`, and `admin` are seeded only once, with the privately configured `EVALUATION_PASSWORD`. The password environment variable does not rotate existing users. Do not reset the database to change a password. Keep this environment isolated from production data and limit its exposure to the evaluation audience where hosting controls permit.

## Release APK

Create a persistent private signing identity once (or reuse the existing release identity):

```sh
python3 scripts/init_release_signing.py /absolute/private/rodic-signing
```

Build with the **verified** public API origin:

```sh
cd android
RODIC_SIGNING_PROPERTIES=/absolute/private/rodic-signing/signing.properties \
  ./gradlew assembleRelease -PapiUrl=https://YOUR_VERIFIED_PUBLIC_HOST
```

Release builds reject local HTTP/default emulator endpoints and missing external signing material. The package remains `com.rodic.site`; the next release is version1.0.3, version code4. Run the acceptance walkthrough on this exact signed artifact, then copy `android/app/build/outputs/apk/release/app-release.apk` to `submission/Rodic-Site-Inspection-v1.0.3.apk`, record its SHA-256 and signing-certificate fingerprint, and regenerate the guide with verified URLs/credentials. Do not include the keystore or signing properties in the submission. The current v1.0.3 debug APK is not the hosted submission build.

**A release-signed APK cannot update an already installed debug-signed APK with the same package.** Keep the debug installation and its pending evidence intact. Use a fresh reviewer device/profile for release validation, or arrange a deliberate migration after all data is synchronized. Do not uninstall or clear data as an automatic workaround. Later release updates must use the same release key and a higher version code.

References: [Android app signing](https://developer.android.com/studio/publish/app-signing), [Caddy automatic HTTPS](https://caddyserver.com/docs/automatic-https), [Caddy reverse proxy](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy).
