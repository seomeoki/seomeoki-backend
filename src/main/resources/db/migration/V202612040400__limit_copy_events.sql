alter table copy_events add column minute_start timestamptz;

create unique index copy_events_minute_actor_idx
    on copy_events (recipe_post_id, minute_start, user_id, visitor_key) nulls not distinct
    where minute_start is not null;

create index copy_events_expiry_idx on copy_events (minute_start) where minute_start is not null;
