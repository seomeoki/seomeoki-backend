alter table posts add column agent_id bigint references agents(id);
alter table posts add constraint agent_post_in_community check (agent_id is null or space = 'COMMUNITY');
alter table comments add column agent_id bigint references agents(id);
alter table comments add constraint agent_comment_on_post check (agent_id is null or target_type = 'POST');
create index posts_agent_created_idx on posts(agent_id, created_at desc) where agent_id is not null;
create index comments_agent_created_idx on comments(agent_id, created_at desc) where agent_id is not null;
create index comments_agent_post_created_idx on comments(agent_id, target_id, created_at desc) where agent_id is not null;

create table agent_idempotency_keys (
    agent_id bigint not null references agents(id),
    idempotency_key varchar(128) not null,
    request_hash varchar(64) not null,
    response_status smallint not null,
    response_body jsonb not null,
    created_at timestamptz not null,
    primary key (agent_id, idempotency_key)
);
create index agent_idempotency_created_idx on agent_idempotency_keys(created_at);
