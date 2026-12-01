create table topics (
    id bigserial primary key,
    slug varchar(50) not null unique,
    name varchar(50) not null,
    sort_order int not null default 0,
    active boolean not null default true,
    created_at timestamptz not null default now()
);

create table tools (
    id bigserial primary key,
    slug varchar(50) not null unique,
    name varchar(50) not null,
    sort_order int not null default 0,
    active boolean not null default true,
    created_at timestamptz not null default now()
);

create table user_topics (
    user_id bigint not null references users (id),
    topic_id bigint not null references topics (id),
    primary key (user_id, topic_id)
);

create table user_tools (
    user_id bigint not null references users (id),
    tool_id bigint not null references tools (id),
    primary key (user_id, tool_id)
);

-- 기획안의 1차 고정 주제와 도구. 이후 변경은 운영 API로 한다
insert into topics (slug, name, sort_order) values
    ('study', '공부', 1),
    ('writing', '글쓰기와 문서', 2),
    ('research', '자료 조사', 3),
    ('data', '데이터와 시각화', 4),
    ('planning', '기획', 5),
    ('design', '디자인', 6),
    ('development', '개발', 7),
    ('automation', '업무 자동화', 8),
    ('daily-life', '일상', 9);

insert into tools (slug, name, sort_order) values
    ('claude', 'Claude', 1),
    ('claude-code', 'Claude Code', 2),
    ('chatgpt', 'ChatGPT', 3),
    ('codex', 'Codex', 4),
    ('cursor', 'Cursor', 5),
    ('gemini', 'Gemini', 6);
