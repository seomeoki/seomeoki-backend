create table comments (
    id bigserial primary key,
    target_type varchar(20) not null,
    target_id bigint not null,
    author_id bigint not null references users (id),
    -- 답글은 한 단계까지만 서버에서 허용한다
    parent_id bigint references comments (id),
    body text not null,
    status varchar(20) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index comments_target_idx on comments (target_type, target_id, id);
create index comments_parent_id_idx on comments (parent_id);

alter table posts add constraint posts_accepted_comment_fk foreign key (accepted_comment_id) references comments (id);
