# AssetCare

Your assets. Their complete history.

## Status

| Part | State |
|---|---|
| API (Java 25, Spring Boot 4) | Built, stages 1 to 9, with reminders and notifications |
| Web app (`web/`, Next.js) | Built. Screens checked by hand against a local API; no automated browser tests |
| Mobile app (`mobile/`, Flutter) | Core field work built. Tried on an Android emulator: sign-in, adding offline, syncing. Camera scan and photo not tried; iOS never built |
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

## Test

```powershell
.\mvnw.cmd test
```

These tests wipe the `assetcare_test` database. Run `flutter test` in `mobile/`, and `npm run build` in `web/` to type-check.

See [docs/architecture.md](docs/architecture.md) for design decisions and gaps.
