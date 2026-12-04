# Rodic Site Inspection

Rodic is a site inspection and RFI (Request for Information) workflow for construction teams. It combines an offline-capable Android app for field engineers, a browser portal for contractors and administrators, and a Spring Boot API backed by PostgreSQL.

> **Project status:** evaluation/demo implementation. It is not configured as a production deployment. See [Known limitations](submission/Known-Limitations.md) and the [verification report](docs/VERIFICATION.md) for current scope and test status.

## What it does

- **Android field app:** engineers sync assigned RFIs, capture inspection notes, decisions, GPS (or why it is unavailable), and photos, then save work offline.
- **Reliable sync:** inspections and photo uploads are queued locally and can be retried. The server checks photo integrity and keeps conflicting submissions for review instead of silently overwriting evidence.
- **Contractor portal:** contractors create and submit RFIs with reference photos; administrators assign engineers; teams review inspection outcomes and evidence.
- **Shared backend:** a Spring Boot API applies role and workflow rules, records audit history, and stores RFI, inspection, photo, and notification data in PostgreSQL.

The active workflow is **Variant D**: an RFI can be submitted up to three times total (the original and two resubmissions). A third rejection closes it permanently.

## Technology

| Component | Technology |
| --- | --- |
| Android app | Kotlin, Jetpack Compose, Room, WorkManager, CameraX |
| Contractor portal | React, TypeScript, Vite |
| API | Java 21, Spring Boot, Spring Security, Flyway |
| Database | PostgreSQL |
| Local orchestration | Docker Compose |

## Run the demo locally

### Requirements

- Docker Engine or Docker Desktop with Compose
- Internet access for the first image and dependency downloads

From the project root, run:

```sh
docker compose up --build
```

Open the portal at [http://localhost:3000](http://localhost:3000). The API is at `http://localhost:8080`; PostgreSQL is exposed locally on port `15432`.

The local demo seeds these accounts: `contractor`, `engineer`, `engineer2`, and `admin`. They use the demo password documented in [DEMO.md](DEMO.md). These credentials and the local HTTP setup are for a trusted development environment only. Do not use them for a public deployment.

Docker Compose uses named volumes for database records and uploaded evidence. To preserve that data, do not run `docker compose down -v`.

## Build the Android app

Install JDK 21 and the Android SDK used by the project (platform 37.2 and build tools 36.0.0), then accept the Android SDK licenses. Set `ANDROID_HOME`, or create `android/local.properties` with your local SDK path:

```properties
sdk.dir=/absolute/path/to/Android/Sdk
```

Build a debug APK configured for the Android emulator:

```sh
cd android
./gradlew assembleDebug
```

For a physical Android device on the same trusted Wi-Fi as the computer running Docker, set the computer’s LAN IP as the API address:

```sh
./gradlew assembleDebug -PapiUrl=http://YOUR_COMPUTER_LAN_IP:8080
```

Install the generated APK from `android/app/build/outputs/apk/debug/app-debug.apk`. The app also lets you enter a server address at first sign-in. It pins that address to the installation so saved evidence is not accidentally sent to a different server.

Release builds require a public HTTPS API URL and signing configuration stored outside the repository. See [deploy/README.md](deploy/README.md). Never commit a signing key, signing properties, Firebase service-account JSON, or runtime secrets.

## Development

- [Architecture](ARCHITECTURE.md) — components, data flow, and sync behavior.
- [Demo walkthrough](DEMO.md) — local demo accounts and workflow.
- [API reference](docs/API.md) — routes, authentication, and request behavior.
- [Requirements](docs/REQUIREMENTS.md) — application requirements.
- [Manual testing guide](MANUAL_TESTING.md) — evaluation walkthrough and safety notes.
- [Verification report](docs/VERIFICATION.md) — recorded checks and remaining gaps.
- [Deployment notes](deploy/README.md) — isolated deployment and release prerequisites.

## Privacy and hosting notes

Inspection photos are evidence files, so a hosted environment needs persistent file storage and durable database backups. The project’s deployment guide assumes persistent storage. If deploying to a free hosting plan, check its storage and database retention limits first; ephemeral storage can lose uploaded photos after restarts or redeploys.

Firebase push notifications are optional for the local workflow. They require matching Android Firebase configuration and a server-side service-account credential supplied outside the repository. Without that credential, notification delivery is unavailable; queued notification records remain in the backend.

## Repository hygiene

The included `.gitignore` excludes local runtime configuration, APK outputs, Android signing files, build products, and Firebase properties. Keep secrets outside the repository and provide them to the deployment platform through its secret/environment-variable settings.

