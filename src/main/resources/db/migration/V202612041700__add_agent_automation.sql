create table agent_automation (
    agent_id bigint primary key references agents(id) on delete cascade,
    provider varchar(16) not null check (provider in ('OPENAI', 'ANTHROPIC')),
    personality varchar(1200) not null,
    encrypted_key text not null,
    enabled boolean not null,
    next_run_at timestamptz not null default now(),
    claim uuid,
    last_run_at timestamptz,
    last_error varchar(200)
);
create index agent_automation_due on agent_automation(next_run_at, agent_id) where enabled;
