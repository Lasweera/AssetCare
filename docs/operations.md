# Running AssetCare in production

One Linux host with Docker: a TLS proxy (Caddy), the API and PostgreSQL. Nothing else is published.

## Deploy

1. Point `DOMAIN` at the host and open ports 80 and 443.
2. `cp .env.prod.example .env.prod`, fill it in, `chmod 600 .env.prod`.
3. `docker compose -f compose.prod.yml --env-file .env.prod up -d --build --wait`

The API refuses to start with development settings. Database migrations run at startup, so take a
backup before every upgrade. Rolling back means restoring that backup: migrations do not reverse.

## Secrets

`DB_PASSWORD`, `JWT_ACCESS_SECRET` and `DATA_KEY` are separate random values. Changing the JWT
secret signs everyone out of current access tokens. Changing `DATA_KEY` breaks existing webhooks.
Keep a copy of `DATA_KEY` away from the backups.

## Backups

```sh
BACKUP_PASSPHRASE=... bash ops/backup.sh                            # daily, from cron
BACKUP_PASSPHRASE=... CONFIRM=restore bash ops/restore.sh <stamp>     # replaces the database
```

Copy the files to another machine. Backups older than `KEEP_DAYS` (30) are deleted locally.
Rehearse a restore on a spare host every quarter. Losing the passphrase loses the backups.

## Monitoring

Port 9090 inside the compose network serves `/actuator/health` and `/actuator/prometheus`. It is not
published. No collector or alerting is set up; connect one and alert on:

| Signal | Metric |
|---|---|
| Availability | `/actuator/health/readiness` |
| Error rate and response time | `http_server_requests_seconds` |
| Database pool | `hikaricp_connections_pending` |
| Failed webhooks | `assetcare_webhooks_failed` |
| Sign-in attacks | `assetcare_auth_login_failures_last_hour` |
| Undelivered mail | `assetcare_mail_failures_total` |
| Storage | `assetcare_storage_bytes`, and free disk on the host |

Logs are JSON on stdout, with the request id that clients see in `X-Request-Id`.

## Limits of this setup

Run one API instance: request limits and sign-in throttling are in memory and files are on a local
volume. There is no failover; a host failure means restoring from backup.

## Checked so far (18 December 2026, on a Windows development machine with Docker Desktop)

- The production stack built and started healthy, with a self-signed certificate for `localhost`.
- A backup restored into a second, empty stack: same row counts, same file checksum, sign-in worked.
- 20 concurrent callers, 20,000 assets: reads up to 400 ms and writes 167 ms at the 95th percentile.

Not checked: a real host, real certificates, real mail delivery, CI, or load beyond the above.
Repeat the load test on the target host:
`./mvnw test -Dtest.excluded=none -Dtest=PerformanceTest`
