create table users (
    id bigserial primary key,
    nickname varchar(20) unique,
    bio varchar(300),
    profile_image_url varchar(500),
    role varchar(20) not null,
    status varchar(20) not null,
    onboarded_at timestamptz,
    withdrawn_at timestamptz,
    created_at timestamptz not null default now()
);

create table social_accounts (
    id bigserial primary key,
    user_id bigint not null references users (id),
    provider varchar(20) not null,
    provider_user_id varchar(100) not null,
    created_at timestamptz not null default now(),
    unique (provider, provider_user_id)
);

create index social_accounts_user_id_idx on social_accounts (user_id);

-- Spring Session JDBC 기본 스키마
create table spring_session (
    primary_id char(36) not null,
    session_id char(36) not null,
    creation_time bigint not null,
    last_access_time bigint not null,
    max_inactive_interval int not null,
    expiry_time bigint not null,
    principal_name varchar(100),
    constraint spring_session_pk primary key (primary_id)
);

create unique index spring_session_ix1 on spring_session (session_id);
create index spring_session_ix2 on spring_session (expiry_time);
create index spring_session_ix3 on spring_session (principal_name);

create table spring_session_attributes (
    session_primary_id char(36) not null,
    attribute_name varchar(200) not null,
    attribute_bytes bytea not null,
    constraint spring_session_attributes_pk primary key (session_primary_id, attribute_name),
    constraint spring_session_attributes_fk foreign key (session_primary_id) references spring_session (primary_id) on delete cascade
);
