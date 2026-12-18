-- Two-step sign-in. The secret is encrypted with DATA_KEY, not stored as is.
alter table users add column mfa_secret text;
alter table users add column mfa_enabled boolean not null default false;
-- The last 30-second step a code was accepted for, so one code cannot be used twice.
alter table users add column mfa_last_step bigint;

create table mfa_recovery_code (
    user_id uuid not null references users (id) on delete cascade,
    code_hash text not null,
    primary key (user_id, code_hash)
);
