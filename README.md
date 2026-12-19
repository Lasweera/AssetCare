# AssetCare

Your assets. Their complete history.

AssetCare keeps a record of the things you own or manage, such as equipment, vehicles and appliances: what was bought,
its warranty, maintenance, repairs, documents and every change since. It has an API, a web app and a phone app, in
English, Sinhala and Tamil.

| Folder | What it holds |
|---|---|
| `backend/` | API: Java 25, Spring Boot 4, PostgreSQL |
| `web/` | Web app: Next.js, React |
| `mobile/` | Phone app: Flutter (Android; iOS not built yet) |
| `i18n/` | Translations shared by all three |
| `docs/` | Design, security and operations notes |

## Status

| Part | State |
|---|---|
| API (Java 25, Spring Boot 4) | Built, stages 1 to 9, with reminders and notifications |
| Web app (`web/`, Next.js) | Built, with browser tests for the main paths |
| Mobile app (`mobile/`, Flutter) | Sign-up, field work and management screens built. Tried on an Android emulator, including photo and document upload. Not tried on a real phone; reading a code with the camera not tried; iOS never built |
| Sinhala and Tamil | Draft translations of web and phone. A native speaker has not checked them |
| Deployment, pilot, security test, legal review | Not done |

What is missing is listed under [Gaps](docs/architecture.md#gaps).
See also [security](docs/security.md) and [operations](docs/operations.md).

## How to run it

The commands are for Windows PowerShell, run from the project folder. You need:

- [Docker Desktop](https://www.docker.com/products/docker-desktop/), running
- A JDK, version 25 or newer (Android Studio's bundled one works)
- [Node.js](https://nodejs.org/) 20.9 or newer
- [Flutter](https://docs.flutter.dev/get-started/install) and Android Studio with an emulator, for the phone app

### 1. First time only

Create the API's settings file (this keeps an existing one):

```powershell
if (-not (Test-Path backend\.env)) { Copy-Item backend\.env.example backend\.env }
```

Open `backend/.env` and fill in `JWT_ACCESS_SECRET` and `DATA_KEY`. Each needs at least 32 random characters, and the
two must differ. This prints one; run it twice:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

Keep `DATA_KEY` unchanged once you have data. Never commit `backend/.env`.

### 2. Start the database and mail catcher

```powershell
docker compose up -d --wait
```

### 3. Start the API (first terminal)

```powershell
cd backend
```

```powershell
.\mvnw.cmd spring-boot:run
```

If it says `JAVA_HOME` is not set, run this first in the same terminal:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
```

Leave it running. It is ready when the log says `Started`.

### 4. Start the web app (second terminal)

```powershell
cd web
```

```powershell
npm install
```

```powershell
npm run dev
```

`npm install` is only needed the first time. The browser does not open by itself: go to **http://localhost:3001**.

### 5. Start the phone app (third terminal)

See which emulators you have, and start one:

```powershell
flutter emulators
```

```powershell
flutter emulators --launch <emulator id>
```

Then run the app:

```powershell
cd mobile
```

```powershell
flutter run
```

The first start takes a few minutes. The emulator reaches the API at `http://10.0.2.2:3000`.

For a phone on a USB cable (not yet tried on a real phone):

```powershell
adb reverse tcp:3000 tcp:3000
```

```powershell
flutter run --dart-define=API_URL=http://localhost:3000
```

For another server, set `API_URL` to its address. Plain http works in debug builds only.

### 6. Create an account

1. Choose **Create account** in the web or phone app. The password needs at least 10 characters.
2. Open **http://localhost:8025**, where all mail sent locally arrives.
3. Open the verification message and follow its link, then sign in.

### Where things are

| What | Address |
|---|---|
| Web app | http://localhost:3001 |
| API | http://localhost:3000/api/v1 |
| API reference | http://localhost:3000/api/docs |
| Mail | http://localhost:8025 |
| PostgreSQL | localhost:5433 |
| Redis | localhost:6380 |

### Using VS Code

Open the project folder, then open three terminals (**Terminal > New Terminal**) and run steps 3 to 5 in them. With the
Flutter extension you can instead open `mobile/lib/main.dart`, pick the emulator in the status bar and press **F5**.

### Stopping

Press `Ctrl+C` in each terminal (`q` for `flutter run`), then:

```powershell
docker compose stop
```

### If something goes wrong

| What you see | What to do |
|---|---|
| `docker` cannot connect | Start Docker Desktop and wait until it is ready |
| Port 3000 or 3001 already in use | The API or web app is already running in another terminal |
| The web page loads but signing in fails | Start the API, and check the database is up with `docker compose ps` |
| The phone app says there is no connection | Check the API is running; on a USB phone, run `adb reverse` again |
| No verification email | Look at http://localhost:8025, not your real inbox |

After changing `mobile/lib/core/db.dart`, run `dart run build_runner build` in `mobile/`. Flyway applies database
migrations when the API starts.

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

API tests, in `backend/` (they wipe the `assetcare_test` database):

```powershell
.\mvnw.cmd test
```

Phone tests, in `mobile/`:

```powershell
flutter test
```

With an emulator running, `flutter test integration_test` there runs the app end to end against a stand-in server.

Browser tests need the API running (start it with `--app.auth-rate-limit=1000 --app.rate-limit=10000`) and a built web app. In `web/`,
run `npm run build`, then `npm run e2e`. Set `PW_CHANNEL=msedge` to use an installed Edge instead of downloading Chromium.

The scanner, storage and text recognition test runs with `OPTIONAL_SERVICES=true`; see `OptionalServicesTest`.

See [docs/architecture.md](docs/architecture.md) for design decisions and gaps.
