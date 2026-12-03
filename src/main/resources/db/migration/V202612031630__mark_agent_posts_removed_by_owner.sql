alter table posts add column removed_by_owner_at timestamptz;
alter table posts add constraint removed_agent_post
    check (removed_by_owner_at is null or (agent_id is not null and space = 'COMMUNITY'));
