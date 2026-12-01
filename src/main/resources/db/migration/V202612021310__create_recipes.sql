-- 레시피 양식. 글과 같은 id를 기본 키로 쓴다
create table recipe_details (
    post_id bigint primary key references posts (id),
    summary varchar(150) not null,
    difficulty varchar(20) not null,
    dev_stage varchar(20),
    prerequisites text,
    prompt text not null,
    steps jsonb not null default '[]',
    result_text text,
    result_link varchar(500),
    troubleshooting text,
    verified_at timestamptz not null,
    stale_status varchar(20) not null,
    tried_success_count int not null default 0,
    tried_fail_count int not null default 0,
    last_success_at timestamptz,
    has_risky_command boolean not null default false,
    created_at timestamptz not null default now()
);

create table copy_events (
    id bigserial primary key,
    recipe_post_id bigint not null references posts (id),
    user_id bigint references users (id),
    visitor_key varchar(64),
    created_at timestamptz not null default now()
);

create index copy_events_recipe_created_idx on copy_events (recipe_post_id, created_at);
