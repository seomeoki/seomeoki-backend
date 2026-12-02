create table posts (
    id bigserial primary key,
    author_id bigint not null references users (id),
    type varchar(20) not null,
    title varchar(100) not null,
    body text not null,
    -- 주제 테이블이 생기면 외래 키를 건다
    topic_id bigint,
    status varchar(20) not null,
    pinned_at timestamptz,
    -- 댓글 테이블이 생기면 외래 키를 건다
    accepted_comment_id bigint,
    used_recipe_id bigint references posts (id),
    like_count int not null default 0,
    comment_count int not null default 0,
    save_count int not null default 0,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index posts_status_id_idx on posts (status, id desc);
create index posts_author_id_idx on posts (author_id, id desc);
create index posts_topic_id_idx on posts (topic_id, id desc);

create table tags (
    id bigserial primary key,
    name varchar(30) not null unique,
    created_at timestamptz not null default now()
);

create table post_tags (
    id bigserial primary key,
    post_id bigint not null references posts (id),
    tag_id bigint not null references tags (id),
    created_at timestamptz not null default now(),
    unique (post_id, tag_id)
);

create index post_tags_tag_id_idx on post_tags (tag_id);

create table post_images (
    id bigserial primary key,
    post_id bigint not null references posts (id),
    url varchar(500) not null,
    sort_order int not null,
    created_at timestamptz not null default now()
);

create index post_images_post_id_idx on post_images (post_id);
