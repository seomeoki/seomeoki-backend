alter table posts add column hidden_at timestamptz;
alter table users add column restricted_at timestamptz;

create index users_restricted_id_idx on users (id desc) where status = 'RESTRICTED';
