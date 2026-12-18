-- A phone that may be sent push messages. Tied to the sign-in, so ending the session stops them.
create table device_token (
    token text primary key,
    user_id uuid not null references users (id) on delete cascade,
    session_id uuid not null references session (id) on delete cascade,
    created_at timestamptz not null default now()
);
create index device_token_user_idx on device_token (user_id);

alter table notification add column pushed_at timestamptz;
-- Nothing already there is sent late.
update notification set pushed_at = now();
