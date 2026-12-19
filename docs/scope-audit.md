# Gaps against the blueprint

Checked 2026-12-18. The section numbers are the blueprint's. Only what is missing or partial is listed.

The backend language is Java and Spring Boot by decision, in place of NestJS. Billing (35), manufacturer and insurer
integrations (24), and SMS (22.2) are cancelled. Hosting, iOS, Google Play and the pilot are deferred.

## Screens (25)

- [x] Phone bottom navigation: Home, Assets, Scan, Activity, Profile (25.4)
- [x] Phone home screen (25.5); business financials are on the web only (25.6)
- [x] Web sidebar: Warranties, Service providers, People and Locations; no business pages in a personal workspace (25.4)
- [x] Web home: greeting, active warranties, attention required, recent assets and activity, quick actions, ownership
      cost (25.5, 25.6)
- [x] Frequently accessed assets and a home screen people can rearrange (25.5, 25.6). The order is kept on the
  account, so web and phone follow each other; the figures and the add and scan buttons stay at the top.
- [x] Asset list: image, warranty indicator, sorting, grid view, bulk actions (25.7)
- [x] Asset header: purchase date, warranty state, location, QR action (25.8)
- [x] Timeline: filter across all pages, who did it, related documents (12, 25.9)
- [x] Guided add-asset steps, saved draft, upload progress on the web (25.10, 25.11); the phone form is listed below
- [x] Charts for cost over time and repair trends (16)

## Phone features (10, 11, 17, 31)

- [x] Maintenance schedules, repair list and statuses, service invitations and service jobs
- [x] Components, document list and preview, costs, recalls, insights, locations and movements
- [x] Workspace switching from the home header
- [x] Warranties and due schedules kept for offline use; an asset's history and records are kept once opened
- [x] Asset list filters (status and condition) and the fuller add form

## Records and workflows

- [x] Asset type, acquisition method, ownership status; custom fields on screen (5.1)
- [x] Business statuses that administrators can set up (5.1)
- [x] Own categories and subcategories on screen (5.2)
- [x] Sharing selected assets with a household member (20)
- [x] Managers limited to their department or location (3.5)
- [x] Resale condition report (13.5)
- [x] Verifying a service provider's identity and organisation (11.4)
- [x] Notifications for a missing warranty document and completed maintenance (9.3, 10.4)
- [x] Quiet hours on the phone; push choice per category (22.3)
- [x] Choosing photographs to transfer (13.3)
- [x] Product lookup when registering, document classification, a switch for automatic reading (23) — product lookup searches this workspace's own register, not an outside product database; on the web only

## Operations and quality

- [x] Administration: abuse reports, support requests, platform categories, integrations, notification monitoring (36).
  Support staff (`SUPPORT_EMAILS`) see only the requests. System health stays on `/actuator`, not on the screen.
- [x] Product usage measures (37): totals only, on the administration screen. Server errors, phone changes and
  refused uploads are counted as the server sees them.
- [x] Phone widget and integration tests, web component tests (33). The web screens are tested in a browser against a
  stand-in server (`web/e2e/ui.spec.ts`), not with a separate component test library.

## Recommended libraries not used (26)

The web app uses plain React and CSS rather than Tailwind, shadcn/ui, TanStack, React Hook Form, Zod, Recharts and
Vitest. The phone app does not use Dio, Freezed or json_serializable, and is not split into the four Clean Architecture
layers. Moving to them changes no behaviour, so it waits for a decision.

## Outside this repository

Figma design (39), official recall feeds (18), social sign-in (4.1, optional), penetration test and legal review (30).
