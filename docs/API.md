# API

All `/api` endpoints require HTTP Basic authentication. Mutations also require the `X-Rodic-Client` header to block cross-origin browser form submission. Use HTTPS except for the isolated local demonstration. Errors use HTTP400/403/404/409/422, as appropriate. Actors are derived from Spring Security.

| Method | Route | Purpose |
|---|---|---|
| GET | /health | Service liveness |
| GET | /api/me | Authenticated identity |
| GET | /api/rfis | Complete authorized RFI snapshot |
| POST | /api/rfis | Create contractor draft |
| PUT | /api/rfis/{id} | Version-checked contractor edit |
| POST | /api/rfis/{id}/submit | Draft to Submitted; new round |
| POST | /api/rfis/{id}/assign | Admin sets engineer ID list |
| POST | /api/rfis/{id}/start | Engineer locks matching revision |
| GET | /api/rfis/{id}/history | Evidence outcomes and audit |
| GET/PUT | /api/rfis/{id}/photos[/{photoId}] | List/add contractor evidence |
| POST | /api/inspections | Stage/replay immutable manifest |
| GET | /api/inspections/{id} | Outcome and photo acknowledgements |
| PUT | /api/inspections/{id}/photos/{photoId} | Verified multipart file upload |
| POST | /api/inspections/{id}/finalize | Commit accepted decision or conflict |
| GET | /api/photos/{id} | Authorized evidence bytes |
| POST | /api/devices | Register FCM token |
| GET | /api/users | Admin engineer choices |

`Api.Manifest` is the canonical request contract. Its UUID is the idempotency key, and the server hashes its normalized serialized record. Each photo specifies UUID, byte count and SHA256 of the saved file. `Api.RfiInput` specifies numeric metre chainages and the expected revision for edits. The server generates human-readable RFI numbers.

Full pull sync avoids missed updates from client clock skew; it does not scale indefinitely. Photo upload resumes at file boundaries. Byte-range resume is a stretch feature and not implemented.
