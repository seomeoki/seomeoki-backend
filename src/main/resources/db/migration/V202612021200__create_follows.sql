create table follows (
    id bigserial primary key,
    follower_id bigint not null references users (id),
    followee_id bigint not null references users (id),
    created_at timestamptz not null default now(),
    unique (follower_id, followee_id),
    check (follower_id <> followee_id)
);

create index follows_followee_id_idx on follows (followee_id);
