-- Questions from users, and reports of something that should not be there.
create table support_request (
    id uuid primary key default gen_random_uuid(),
    kind text not null check (kind in ('SUPPORT', 'ABUSE')),
    -- Empty when someone who is not signed in reports a public page.
    user_id uuid references users (id) on delete cascade,
    asset_id uuid references asset (id) on delete set null,
    subject text not null,
    message text not null,
    status text not null default 'OPEN' check (status in ('OPEN', 'RESOLVED')),
    reply text,
    handled_by_id uuid references users (id) on delete set null,
    handled_at timestamptz,
    created_at timestamptz not null default now()
);
create index support_request_status_idx on support_request (status, created_at);
create index support_request_user_idx on support_request (user_id, created_at);

-- Daily totals only: no person, address or workspace.
create table usage_count (
    day date not null,
    name text not null,
    total bigint not null,
    primary key (day, name)
);
