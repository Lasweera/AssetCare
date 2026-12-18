# Security and privacy

## In place, with automated tests

- Argon2id passwords, 15-minute access tokens, rotating refresh tokens with reuse detection,
  revocable sessions, email verification, expiring reset links.
- Every route refuses anonymous callers unless listed as public, and every workspace route refuses
  people from other workspaces. A test walks all routes, so a new one without a check fails it.
- Request limits per client, sign-in throttling per address, body and upload size limits.
- Uploads are recognised by content and served only as downloads. CSV cells cannot run as formulas.
- Security headers, one allowed web origin, errors without internals.
- Webhook secrets encrypted at rest; tokens and API keys stored only as hashes.
- Account data export and account closure.
- Optional two-step sign-in with an authenticator app and single-use recovery codes.
- Platform administration only for listed, verified addresses with two-step sign-in on.
- Optional ClamAV scanning; when it is on and unreachable, uploads are refused.

Dependencies are checked against osv.dev in CI and weekly.

## Not done: decide before launch

- **Penetration test.** None has been done. The blueprint requires one.
- **Legal review** against Sri Lanka's Personal Data Protection Act and any other law that applies,
  including a privacy notice, consent records and retention periods.
- **Closing an account** removes name, email and every way of signing in. Asset records and uploaded
  documents remain, and audit entries keep IP addresses. Confirm this is lawful and tell users.
- **Two-step sign-in is optional** for ordinary accounts.
- **Malware scanning is off by default.** Turn it on for a public service (`COMPOSE_PROFILES=scan`, `CLAMAV_HOST=clamav`).
  ClamAV needs about 3 GB of memory.
- **Files and database are not encrypted by the application.** Encrypt the host disk.
- **No static analysis tool** runs beyond the compiler.
- The audit log can be changed by anyone holding the database password.
