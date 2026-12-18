# Database

Generated from the migrations in `backend/src/main/resources/db/migration`. Nearly every record table also carries
`workspace_id`, which scopes it to the workspace that wrote it; those links are left out of the diagram to keep it
readable.

## Relationships

```mermaid
erDiagram
  workspace ||--o{ users : default_workspace_id
  users ||--o{ session : user_id
  users ||--o{ auth_token : user_id
  users ||--o{ workspace_member : user_id
  location ||--o{ workspace_member : location_id
  department ||--o{ workspace_member : department_id
  asset_category ||--o{ asset_category : parent_id
  asset_category ||--o{ asset : category_id
  document ||--o{ asset : photo_document_id
  location ||--o{ asset : location_id
  asset ||--o{ qr_code : asset_id
  asset ||--o{ purchase : asset_id
  asset ||--o{ document : asset_id
  document ||--o{ document_version : document_id
  asset ||--o{ warranty : asset_id
  asset_component ||--o{ warranty : component_id
  warranty ||--o{ warranty_claim : warranty_id
  asset ||--o{ maintenance_plan : asset_id
  asset ||--o{ usage_reading : asset_id
  asset ||--o{ maintenance_record : asset_id
  maintenance_plan ||--o{ maintenance_record : plan_id
  asset ||--o{ repair : asset_id
  repair ||--o{ service_invitation : repair_id
  asset ||--o{ asset_component : asset_id
  repair ||--o{ asset_component : repair_id
  asset_component ||--o{ asset_component : replaces_id
  asset ||--o{ inspection : asset_id
  asset ||--o{ asset_event : asset_id
  asset ||--o{ ownership_transfer : asset_id
  asset ||--o{ ownership_period : asset_id
  asset ||--o{ asset_record_grant : asset_id
  asset ||--o{ asset_assignment : asset_id
  asset ||--o{ asset_movement : asset_id
  users ||--o{ notification : user_id
  asset ||--o{ notification : asset_id
  location ||--o{ asset_audit : location_id
  asset ||--o{ asset_audit_item : asset_id
  location ||--o{ asset_audit_item : found_location_id
  location ||--o{ asset_audit_item : expected_location_id
  asset_audit ||--o{ asset_audit_item : audit_id
  asset ||--o{ asset_cost : asset_id
  asset ||--o{ asset_insurance : asset_id
  asset ||--o{ recall_review : asset_id
  recall_notice ||--o{ recall_review : recall_id
  users ||--o{ idempotency_key : user_id
  users ||--o{ api_key : created_by_id
  webhook ||--o{ webhook_delivery : webhook_id
  users ||--o{ handover : created_by_id
  users ||--o{ notification_preference : user_id
  users ||--o{ notification_setting : user_id
  users ||--o{ workspace_mute : user_id
  users ||--o{ saved_filter : user_id
  users ||--o{ mfa_recovery_code : user_id
  users ||--o{ device_token : user_id
  session ||--o{ device_token : session_id
  users ||--o{ user_consent : user_id
```

## Tables

```mermaid
erDiagram
  api_key {
    uuid id PK
    uuid workspace_id
    uuid created_by_id
    text name
    text key_hash
    bool can_write
    timestamptz expires_at
    timestamptz revoked_at
    timestamptz last_used_at
    timestamptz created_at
  }
  asset {
    uuid id PK
    text public_code
    uuid workspace_id
    uuid category_id
    uuid location_id
    text name
    text description
    text brand
    text manufacturer
    text model
    text serial_number
    text sku
    asset_status status
    asset_condition condition
    jsonb custom_fields
    text_array tags
    int4 version
    timestamptz archived_at
    uuid created_by_id
    timestamptz created_at
    timestamptz updated_at
    text barcode
    text external_product_id
    text condition_label
    uuid photo_document_id
  }
  asset_assignment {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    uuid member_id
    uuid department_id
    timestamptz assigned_at
    timestamptz returned_at
    uuid assigned_by_id
    text assignee_name
    date due_back_on
    text note
    asset_condition return_condition
    text return_note
  }
  asset_audit {
    uuid id PK
    uuid workspace_id
    text name
    uuid location_id
    date scheduled_on
    text status
    uuid created_by_id
    timestamptz created_at
    timestamptz completed_at
  }
  asset_audit_item {
    uuid id PK
    uuid audit_id
    uuid asset_id
    uuid expected_location_id
    bool expected
    text result
    uuid found_location_id
    asset_condition condition
    text note
    uuid verified_by_id
    timestamptz verified_at
    text resolution
  }
  asset_category {
    uuid id PK
    uuid workspace_id
    uuid parent_id
    text name
  }
  asset_component {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    text name
    text manufacturer
    text model
    text serial_number
    date installed_on
    date removed_on
    uuid replaces_id
    timestamptz created_at
    asset_condition condition
    uuid repair_id
  }
  asset_cost {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    text kind
    numeric amount
    bpchar currency
    date incurred_on
    text note
    uuid created_by_id
    timestamptz created_at
    timestamptz voided_at
  }
  asset_event {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    text type
    timestamptz occurred_at
    text summary
    uuid actor_id
    text source
    verification_status verification
    uuid record_id
    uuid supersedes_id
    timestamptz created_at
  }
  asset_insurance {
    uuid asset_id PK
    uuid workspace_id PK
    numeric replacement_value
    bpchar currency
    text insurer
    text policy_number
    date insured_until
    timestamptz updated_at
  }
  asset_movement {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    uuid from_location_id
    uuid to_location_id
    text reason
    uuid moved_by_id
    timestamptz moved_at
    text status
    text custodian_name
    uuid decided_by_id
    timestamptz decided_at
  }
  asset_record_grant {
    uuid id PK
    uuid asset_id
    uuid source_workspace_id
    uuid recipient_workspace_id
    record_category category
    uuid transfer_id
    timestamptz created_at
  }
  audit_log {
    uuid id PK
    text action
    uuid actor_id
    uuid workspace_id
    text target_id
    text ip_address
    jsonb metadata
    timestamptz created_at
  }
  auth_token {
    uuid id PK
    uuid user_id
    token_purpose purpose
    text token_hash
    timestamptz expires_at
    timestamptz used_at
    timestamptz created_at
  }
  change_log {
    int8 id PK
    int8 tx
    uuid workspace_id
    uuid asset_id
    text kind
  }
  cost_line {
    uuid asset_id
    uuid workspace_id
    text kind
    bpchar currency
    numeric amount
    date occurred_on
    bool estimate
  }
  department {
    uuid id PK
    uuid workspace_id
    text name
    text kind
    timestamptz archived_at
  }
  device_token {
    text token PK
    uuid user_id
    uuid session_id
    timestamptz created_at
  }
  document {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    document_type type
    text title
    date expires_on
    timestamptz deleted_at
    uuid created_by_id
    timestamptz created_at
    uuid record_id
  }
  document_version {
    uuid id PK
    uuid document_id
    int4 version
    text storage_key
    text original_name
    text mime_type
    int4 size_bytes
    text sha256
    uuid uploaded_by_id
    timestamptz created_at
  }
  handover {
    uuid id PK
    uuid workspace_id
    uuid created_by_id
    text recipient_email
    text name
    text brand
    text model
    text serial_number
    date purchased_on
    numeric price
    bpchar currency
    text invoice_number
    int4 warranty_months
    text status
    timestamptz expires_at
    timestamptz created_at
  }
  idempotency_key {
    uuid user_id PK
    text key PK
    text request_hash
    int4 status
    text content_type
    bytea body
    timestamptz created_at
  }
  inspection {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    timestamptz inspected_at
    uuid inspector_id
    asset_condition condition
    jsonb checklist
    text observations
    text defects
    text recommendation
  }
  location {
    uuid id PK
    uuid workspace_id
    text name
    text address
    timestamptz archived_at
  }
  maintenance_plan {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    text title
    schedule_kind kind
    int4 interval_days
    text usage_unit
    numeric usage_interval
    date next_due_on
    numeric next_due_usage
    bool active
    timestamptz created_at
    text purpose
  }
  maintenance_record {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    uuid plan_id
    text title
    text description
    maintenance_status status
    date scheduled_on
    timestamptz completed_at
    uuid assignee_id
    text provider_name
    numeric cost
    bpchar currency
    text parts_used
    text notes
    int4 version
    timestamptz created_at
    timestamptz updated_at
  }
  mfa_recovery_code {
    uuid user_id PK
    text code_hash PK
  }
  notification {
    uuid id PK
    uuid user_id
    uuid workspace_id
    text type
    text title
    text body
    timestamptz read_at
    timestamptz created_at
    text category
    uuid asset_id
    text dedupe_key
    bool in_app
    bool email_pending
    timestamptz pushed_at
  }
  notification_preference {
    uuid user_id PK
    text category PK
    bool in_app
    bool email
  }
  notification_setting {
    uuid user_id PK
    int4 remind_days_before
    int2 quiet_from
    int2 quiet_to
  }
  ownership_period {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    timestamptz started_at
    timestamptz ended_at
    uuid transfer_id
    text asset_name
  }
  ownership_transfer {
    uuid id PK
    uuid asset_id
    uuid from_workspace_id
    uuid to_workspace_id
    text recipient_email
    transfer_status status
    text_array shared_categories
    uuid initiated_by_id
    timestamptz expires_at
    timestamptz responded_at
    timestamptz created_at
  }
  purchase {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    date purchased_on
    numeric price
    bpchar currency
    text vendor
    text location
    text invoice_number
    text payment_ref
    text notes
    uuid created_by_id
    timestamptz created_at
    timestamptz updated_at
  }
  qr_code {
    uuid id PK
    uuid asset_id
    text token
    bool is_public
    text_array public_fields
    timestamptz expires_at
    timestamptz revoked_at
    timestamptz created_at
  }
  recall_notice {
    uuid id PK
    uuid workspace_id
    text title
    text authority
    date announced_on
    text brand
    text model
    text serial_from
    text serial_to
    text risk
    text recommended_action
    text source_url
    date checked_on
    timestamptz created_at
  }
  recall_review {
    uuid recall_id PK
    uuid asset_id PK
    text status
    text note
    uuid reviewed_by_id
    timestamptz reviewed_at
  }
  repair {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    text issue
    text description
    text diagnosis
    text actions
    repair_status status
    verification_status verification
    date started_on
    date completed_on
    numeric labour_cost
    numeric parts_cost
    bpchar currency
    int4 version
    uuid created_by_id
    timestamptz created_at
    timestamptz updated_at
    text provider_name
    text technician
  }
  saved_filter {
    uuid id PK
    uuid user_id
    uuid workspace_id
    text name
    text query
  }
  service_invitation {
    uuid id PK
    uuid repair_id
    text provider_email
    uuid provider_workspace_id
    invitation_status status
    text_array shared_fields
    timestamptz expires_at
    timestamptz created_at
    uuid invited_by_id
    uuid accepted_by_id
  }
  session {
    uuid id PK
    uuid user_id
    text refresh_token_hash
    text previous_token_hash
    text user_agent
    text ip_address
    timestamptz expires_at
    timestamptz revoked_at
    timestamptz last_used_at
    timestamptz created_at
  }
  usage_reading {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    text unit
    numeric value
    timestamptz read_at
  }
  user_consent {
    int8 id PK
    uuid user_id
    text purpose
    bool granted
    timestamptz recorded_at
  }
  users {
    uuid id PK
    text email
    text password_hash
    timestamptz email_verified_at
    user_status status
    text display_name
    text language
    bpchar currency
    text time_zone
    timestamptz created_at
    timestamptz updated_at
    text mfa_secret
    bool mfa_enabled
    int8 mfa_last_step
    text date_format
    text units
    text theme
    bool large_text
    bool reduced_motion
    uuid default_workspace_id
  }
  warranty {
    uuid id PK
    uuid asset_id
    uuid workspace_id
    uuid component_id
    text name
    text provider
    warranty_type type
    date starts_on
    date ends_on
    text coverage
    text exclusions
    text claim_contact
    uuid document_id
    timestamptz created_at
    timestamptz updated_at
  }
  warranty_claim {
    uuid id PK
    uuid warranty_id
    date submitted_on
    text reference
    text reason
    text status
    text notes
    text resolution
    timestamptz created_at
  }
  webhook {
    uuid id PK
    uuid workspace_id
    text url
    text secret
    text_array topics
    timestamptz created_at
  }
  webhook_delivery {
    uuid id PK
    uuid webhook_id
    text event_type
    text payload
    text status
    int4 attempts
    int4 response_status
    timestamptz next_attempt_at
    timestamptz created_at
  }
  workspace {
    uuid id PK
    text name
    workspace_type type
    timestamptz created_at
    timestamptz updated_at
    text industry
    text contact_email
    text contact_phone
    text address
  }
  workspace_invitation {
    uuid id PK
    uuid workspace_id
    text email
    member_role role
    text token_hash
    invitation_status status
    uuid invited_by_id
    timestamptz expires_at
    timestamptz responded_at
    timestamptz created_at
  }
  workspace_logo {
    uuid workspace_id PK
    text mime_type
    bytea content
  }
  workspace_member {
    uuid id PK
    uuid workspace_id
    uuid user_id
    member_role role
    timestamptz created_at
    uuid department_id
    uuid location_id
    text job_title
    bool suspended
  }
  workspace_mute {
    uuid user_id PK
    uuid workspace_id PK
  }
```
