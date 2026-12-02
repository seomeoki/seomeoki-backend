-- 글에 쓴 도구와 그 도구로 쓴 모델 이름
create table post_tools (
    id bigserial primary key,
    post_id bigint not null references posts (id),
    tool_id bigint not null references tools (id),
    model_name varchar(100),
    created_at timestamptz not null default now(),
    unique (post_id, tool_id)
);

create index post_tools_tool_id_idx on post_tools (tool_id, post_id);

alter table tried add constraint tried_tool_fk foreign key (tool_id) references tools (id);
