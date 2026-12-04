# Architecture

```mermaid
flowchart LR
  Android[Native Kotlin / Compose] --> Room[(Room: cached RFIs, drafts, outbox)]
  Android --> Files[App-private photo files]
  Worker[WorkManager] --> Room
  Worker --> API[Spring Boot API]
  Portal[React contractor portal] --> API
  API --> DB[(PostgreSQL)]
  API --> Blobs[Persistent evidence volume]
  API --> Notify[Notification outbox / FCM]
```

```mermaid
erDiagram
  APP_USER ||--o{ RFI : owns
  RFI ||--o{ INSPECTION : receives
  INSPECTION ||--o{ PHOTO : contains
  RFI ||--o{ PHOTO : reference_photos
  RFI ||--o{ NOTIFICATION : assignment
  APP_USER ||--o{ DEVICE_TOKEN : registers
  RFI ||--o{ AUDIT : changes
  INSPECTION ||--o{ AUDIT : changes
```

```mermaid
sequenceDiagram
  participant Phone
  participant Room
  participant API
  participant DB
  participant Files
  Phone->>Files: Save resized photos under persistent UUIDs
  Phone->>Room: Transaction: immutable manifest + outbox
  Phone-->>Phone: Saved on this phone
  Phone->>API: POST manifest (stable UUID)
  API->>DB: Lock RFI; insert/replay fingerprinted inspection
  loop Missing photos
    Phone->>API: PUT photo UUID + bytes
    API->>Files: Verify digest, fsync and atomic rename
    API->>DB: Record verified photo
  end
  Phone->>API: Finalize
  API->>DB: Lock RFI and inspection; check all photos, versions, permissions
  API->>DB: Accept or preserve conflict; audit atomically
  API-->>Phone: Stable final outcome
  Phone->>Room: Record acknowledgement
```

`Api.java` owns transaction boundaries. `Policy.java` owns base conflict/deadline/time decisions. The RFI row lock serializes edits and competing finalizations. The partial unique index permits only one accepted inspection per `(rfi_id, round)`. Replay returns the prior inspection rather than inserting another. Both Inspected and final decision transitions are audited inside the same transaction.

The Room outbox survives process death. WorkManager's periodic reconciliation covers a crash between committing a job and scheduling immediate work. Pull sync takes a complete authorized snapshot rather than relying on wall-clock cursors; it replaces only cached requests, never drafts or queued evidence. This is appropriate for the bounded demo dataset; pagination and a transactional change stream are future scaling work.

Android draft snapshots retain the inspected request revision even when the cached server request changes. The backend checks that revision again only after the manifest and photos are durable. Conflicting evidence is preserved and clearly labeled.
