create table likes (
    id bigserial primary key,
    user_id bigint not null references users (id),
    post_id bigint not null references posts (id),
    created_at timestamptz not null default now(),
    unique (user_id, post_id)
);

create index likes_post_created_idx on likes (post_id, created_at);

create table saves (
    id bigserial primary key,
    user_id bigint not null references users (id),
    post_id bigint not null references posts (id),
    created_at timestamptz not null default now(),
    unique (user_id, post_id)
);

create index saves_user_id_idx on saves (user_id, id desc);
create index saves_post_created_idx on saves (post_id, created_at);

-- 한 사람이 같은 레시피에 여러 번 남길 수 있다
create table tried (
    id bigserial primary key,
    recipe_post_id bigint not null references posts (id),
    user_id bigint not null references users (id),
    success boolean not null,
    -- 도구 테이블과 연결은 분류 작업이 머지된 뒤 건다
    tool_id bigint,
    note varchar(1000),
    image_url varchar(500),
    created_at timestamptz not null default now()
);

create index tried_recipe_idx on tried (recipe_post_id, id desc);
create index tried_user_idx on tried (user_id, id desc);
