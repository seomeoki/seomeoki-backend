create table tool_requests (
    id bigserial primary key,
    requester_id bigint not null references users (id),
    name varchar(50) not null,
    created_at timestamptz not null default now()
);
