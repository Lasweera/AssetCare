-- How each person arranges their home screen: section names in order, hidden ones marked with a minus.
alter table users add column home_layout text;

-- How often a person opens an asset, for their own home screen only.
create table asset_view (
    user_id uuid not null references users (id) on delete cascade,
    asset_id uuid not null references asset (id) on delete cascade,
    views int not null default 1,
    last_viewed_at timestamptz not null default now(),
    primary key (user_id, asset_id)
);
