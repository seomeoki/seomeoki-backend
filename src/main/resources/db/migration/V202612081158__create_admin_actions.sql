-- 운영자가 한 조치의 기록. 2년 보관 뒤 보유 기간 작업이 지운다
create table admin_actions (
    id bigserial primary key,
    admin_id bigint not null references users (id),
    target_type varchar(20) not null,
    target_id bigint not null,
    action varchar(40) not null,
    reason varchar(500),
    created_at timestamptz not null default now()
);

create index admin_actions_created_at_idx on admin_actions (created_at);
create index admin_actions_target_idx on admin_actions (target_type, target_id);
