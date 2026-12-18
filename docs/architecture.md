# Architecture notes

A Spring Boot modular monolith over PostgreSQL. Packages under `com.assetcare` follow features.
Spring Data JPA for queries, Flyway for the schema (`db/migration`). Only the tables in use
have entities.

## Decisions

- **Ownership.** `asset.workspace_id` is the current owner. History rows keep the workspace
  that created them. A transfer never moves them; `asset_record_grant` opens chosen
  categories to the new owner. Documents are not a category, except photos.
- **Tenant isolation.** Workspace routes go through `AccessService.require`. Non-members get 404.
- **Roles.** A fixed permission map (`MemberRole`), not the role and permission tables in the
  blueprint. Add tables when custom roles are needed.
- **Sessions.** 15-minute access tokens, checked against the session row on every request.
  Refresh tokens rotate, and reuse ends the session. Web clients send `X-Client: web` and
  receive the refresh token as an HttpOnly SameSite=Strict cookie.
- **Errors.** RFC 9457 problem details.
- **Asset routes** are nested under the workspace (`/workspaces/{id}/assets`), not `/assets` as in
  the blueprint, so every request names its tenant. `AssetAccess` checks membership, then ownership.
- **Asset permissions.** Owners and admins do everything. Managers and members view and edit.
  Only owners and admins archive, remove documents, or make anything public. Staff see nothing
  until asset assignment exists.
- **No hard deletes** for assets or documents. Updates to an asset need its current `version`.
- **Documents.** Stored on local disk behind `FileStorage` (`STORAGE_DIR`). Type is detected from
  the file content (PDF, PNG, JPEG, WebP, up to 10 MB). Downloads are authorised and audited.
- **Transfer.** Owners and admins only. The recipient signs in with the invited, verified email
  and picks a workspace. Nothing is shared unless chosen (purchases, warranties, photos, repairs,
  maintenance, inspections, components). The
  previous owner loses access to the asset; their records stay stored. Description, tags and
  custom fields are cleared, QR codes become private, and payment references, notes, claims and
  non-photo documents are never passed on. Shared records are read-only.
- **Passport.** JSON format `assetcare.passport` version 2, plus CSV (timeline) and PDF exports.
  Document files are not bundled, and there is no import.
- **Maintenance.** Plans are one-time, date-recurring, usage-based or manual inspection. Due state
  is computed when read. The next occurrence counts from when work was done or marked missed.
  Readings only go up per unit.
- **Service providers** need no workspace. An emailed invitation (7 days to accept) opens one
  repair and the chosen fields. Access ends when the repair closes, the owner revokes it, or the
  asset changes hands. Flow: diagnosis, owner approval, completion, owner review. What a provider
  submits is labelled PROVIDER_SUBMITTED, then OWNER_APPROVED; an owner edit resets it to
  OWNER_REPORTED. Provider identity is never verified.
- **Inherited records** are read-only and omit costs, notes, technicians and inspector identity.
- **Business.** Stored and queried with plain SQL (`JdbcClient`), not entities. One open
  assignment and one pending move per asset. Moves by someone without MANAGE_ASSETS wait for
  approval. STAFF reach only their own assignments (`/my-assets`). Suspension removes access
  at once. An audit fixes its expected list when it starts.
- **Reports** are JSON, CSV or PDF. Amounts are kept per currency.
- **Intelligence** is rule-based; no AI or outside service is used. `cost_line` (a view) is the
  one definition of ownership cost: recoveries are negative, unfinished repairs are estimates and
  stay out of totals.
- **Document reading** covers text PDFs only, saves nothing, and reads slashed dates day first.
- **Recall notices** are typed in per workspace. Matching needs brand and model; a serial range
  makes it exact or rules it out.
- **Recovery pack** is a ZIP (inventory PDF and CSV, evidence files), up to 50 assets and 100 MB.
- **Offline sync, what a client does.** Queue changes locally and replay them in order, each with a
  unique `Idempotency-Key` (kept 30 days). Server ids are assigned by the server, so map local ids
  as creations succeed. On 409 reload and let the user decide; send `version` when editing assets,
  repairs and maintenance records. Pull with `GET .../sync/changes?since=cursor`, refetch what is
  listed (following `next` for more pages), delete what is in `removed`, and delete everything for a workspace that returns 404.
  A request that died midway keeps returning 409 for its key: check the data before retrying
  under a new key.
- **API keys** act as their creator, in one workspace, on an allow-list of routes. They expire
  (90 days by default) and cannot manage people, keys, webhooks, sharing or ownership.
- **Webhooks** carry ids only, signed `HMAC-SHA256(secret, timestamp + "." + body)`. https to public
  addresses, no redirects, six attempts. Signing secrets are encrypted with `DATA_KEY`. Also block private
  egress at the network in production.
- **Retailer handovers** pre-fill an asset, purchase and warranty for the invited email to accept.
  The sender is not verified as a retailer.
- **QR codes** hold a random token in a web URL (`WEB_ORIGIN/p/{token}`). The public passport shows
  only the public ID and the fields the owner approved.
- **History.** `asset_event` is append-only by convention, `audit_log` by database trigger.

## Gaps

Needs an account, credentials or an outside party:

- Push notifications (needs Firebase and Apple credentials). SMS is not planned. The phone shows reminders only
  when the app syncs. In-app and email reminders work.
- Official recall feeds and cloud-storage integrations. Recalls are
  checked only against notices a workspace enters.
- Verification of service providers and retailers, a provider directory and technician accounts.
- A platform administration console. Billing and manufacturer or insurer integrations are not planned.
- Deployment, then a pilot once hosted. A penetration test and legal review.

Not built:

- Web: no automated browser or unit tests. Screens are English only.
- Mobile: covers assets, capture, scanning, reminders, history and the offline queue. Warranties,
  purchases, assignments, transfers, audits, reports and settings are on the web only. English only.
  Records waiting to be sent are not listed on the asset they belong to. The local database is not
  encrypted by the app. No app icon, release signing or store listing.
- Sinhala and Tamil translations (they need a translator), and PDF fonts for them: the PDF
  passport prints those scripts as `?`.
- OCR of photos and scans. Only text inside PDFs is read.
- Object storage: uploads are on local disk. Move to an S3-compatible store before running a
  second instance. Uploads are not scanned for malware or encrypted by the application.
- MFA.
- PDF reports list each row as text, not as a table.
- Public QR pages do not show service history.
- A previous owner cannot read their own records after a transfer. Export first.
- The change log and webhook delivery history are never pruned.
- Rate limits are held in memory. Use Redis before running a second instance.

## Still to do from Stage 1

User journeys, the Figma design system and an ERD drawing.
