create table wiki_documents (
    id bigserial primary key,
    slug varchar(100) not null unique,
    title varchar(100) not null,
    kind varchar(20) not null,
    -- 편집 충돌 확인에 쓰는 현재 판 번호
    current_revision_no int not null default 0,
    locked boolean not null default false,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index wiki_documents_kind_idx on wiki_documents (kind, id desc);

-- 판마다 본문 전체를 저장한다. 되돌리기도 새 판이다
create table wiki_revisions (
    id bigserial primary key,
    document_id bigint not null references wiki_documents (id),
    -- 탈퇴하면 익명으로 표시할 수 있도록 비울 수 있다
    editor_id bigint references users (id),
    revision_no int not null,
    body text not null,
    summary varchar(200),
    reverted_from int,
    created_at timestamptz not null default now(),
    unique (document_id, revision_no)
);

create index wiki_revisions_editor_id_idx on wiki_revisions (editor_id);

create table wiki_sources (
    id bigserial primary key,
    document_id bigint not null references wiki_documents (id),
    post_id bigint not null references posts (id),
    created_at timestamptz not null default now(),
    unique (document_id, post_id)
);

create index wiki_sources_post_id_idx on wiki_sources (post_id);
