create table reports (
    id bigserial primary key,
    reporter_id bigint not null references users (id),
    target_type varchar(20) not null,
    target_id bigint not null,
    reason varchar(30) not null,
    detail varchar(1000),
    status varchar(20) not null,
    handled_by bigint references users (id),
    action varchar(30),
    action_reason varchar(500),
    handled_at timestamptz,
    created_at timestamptz not null default now()
);

-- 같은 사람이 처리 전인 같은 대상을 다시 신고하지 못하게 한다
create unique index reports_pending_dedup_idx on reports (reporter_id, target_type, target_id)
    where status = 'PENDING';

create index reports_status_idx on reports (status, id desc);
create index reports_target_idx on reports (target_type, target_id);

-- 신고 조치 알림처럼 사유를 함께 보여 줄 때 쓴다
alter table notifications add column message varchar(500);
