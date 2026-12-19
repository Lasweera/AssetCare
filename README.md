# AssetCare

Your assets. Their complete history.

## Status

| Part | State |
|---|---|
| API (Java 25, Spring Boot 4) | Built, stages 1 to 9, with reminders and notifications |
| Web app (`web/`, Next.js) | Built, with browser tests for the main paths |
| Mobile app (`mobile/`, Flutter) | Field work and management screens built. Tried on an Android emulator, including photo and document upload. Not tried on a real phone; reading a code with the camera not tried; iOS never built |
| Sinhala and Tamil | Draft translations of web and phone. A native speaker has not checked them |
| Deployment, pilot, security test, legal review | Not done |

What is missing is listed under [Gaps](docs/architecture.md#gaps).
See also [security](docs/security.md) and [operations](docs/operations.md).

## Run it locally

Needs Docker and a JDK 25 or newer. Maven comes with the wrapper.
If `java` is not installed, Android Studio's bundled JDK works:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
```

```powershell
docker compose up -d --wait
```

```powershell
cd backend
```

Copy `.env.example` to `.env` and set `JWT_ACCESS_SECRET`, then:

```powershell
.\mvnw.cmd spring-boot:run
```

- API: http://localhost:3000/api/v1
- API reference: http://localhost:3000/api/docs
- Outgoing email (Mailpit): http://localhost:8025

PostgreSQL listens on 5433 and Redis on 6380. Flyway applies migrations at startup.

## Web app

With the API running:

```powershell
cd web
```

```powershell
npm install
```

```powershell
npm run dev
```

It serves http://localhost:3001 and forwards `/api` to `API_URL` (default http://localhost:3000).

## Mobile app

With the API running and an Android emulator open:

```powershell
cd mobile
```

```powershell
flutter run
```

The emulator reaches the API at http://10.0.2.2:3000. For another server, add
`--dart-define=API_URL=https://your.server`. Plain http works in debug builds only.
After changing `lib/core/db.dart`, run `dart run build_runner build`.

## Optional services

Each is off until configured (names as in `backend/.env`; see `compose.prod.yml` for production).

| Feature | Setting |
|---|---|
| Malware scanning of uploads (ClamAV) | `CLAMAV_HOST` |
| S3-compatible storage instead of a local directory | `S3_ENDPOINT`, `S3_BUCKET`, `S3_ACCESS_KEY`, `S3_SECRET_KEY` |
| Reading photos and scans (Tesseract; on in the Docker image) | `OCR_COMMAND`, `OCR_LANGUAGES` |
| Request limits shared between instances (Redis) | `REDIS_URL` |
| Platform administrators (they must turn on two-step sign-in) | `ADMIN_EMAILS` |
| Support staff, who only answer requests and reports | `SUPPORT_EMAILS` |
| Android push notifications | `FCM_CREDENTIALS` and the app build values below |

`docker compose --profile full up -d` starts ClamAV and SeaweedFS for development.

For push, create a free Firebase project, add an Android app with the package `com.assetcare.assetcare`, give the API
the service account file, and build the app with
`--dart-define=FCM_PROJECT_ID=... --dart-define=FCM_APP_ID=... --dart-define=FCM_API_KEY=... --dart-define=FCM_SENDER_ID=...`.
Push has been delivered to the Android emulator, but not yet to a real phone. The values come from the app's
`google-services.json`; keep it and the service account file in `ops/secrets/`, which git ignores.

## Translations

Edit `i18n/translations.txt`, then run `node i18n/build.mjs` and `flutter gen-l10n` in `mobile/`.

## Test

```powershell
.\mvnw.cmd test
```

These tests wipe the `assetcare_test` database. Run `flutter test` in `mobile/`.
With an emulator running, `flutter test integration_test` there runs the app end to end against a stand-in server.

Browser tests need the API running (start it with `--app.auth-rate-limit=1000 --app.rate-limit=10000`) and a built web app. In `web/`,
run `npm run build`, then `npm run e2e`. Set `PW_CHANNEL=msedge` to use an installed Edge instead of downloading Chromium.

The scanner, storage and text recognition test runs with `OPTIONAL_SERVICES=true`; see `OptionalServicesTest`.

See [docs/architecture.md](docs/architecture.md) for design decisions and gaps.
