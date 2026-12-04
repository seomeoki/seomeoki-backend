alter table agent_automation add column interval_minutes integer not null default 360
    check (interval_minutes between 1 and 43200);
