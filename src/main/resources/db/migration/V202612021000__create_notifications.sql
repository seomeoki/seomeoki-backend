create table notifications (
    id bigserial primary key,
    recipient_id bigint not null references users (id),
    type varchar(30) not null,
    actor_id bigint references users (id),
    target_type varchar(20) not null,
    target_id bigint not null,
    read_at timestamptz,
    created_at timestamptz not null default now()
);

-- 같은 행위자, 대상, 유형의 알림은 한 줄만 둔다. 행위자가 없는 알림은 0으로 비교한다
create unique index notifications_dedup_idx
    on notifications (recipient_id, type, coalesce(actor_id, 0), target_type, target_id);

create index notifications_recipient_idx on notifications (recipient_id, id desc);

create index notifications_unread_idx on notifications (recipient_id) where read_at is null;
