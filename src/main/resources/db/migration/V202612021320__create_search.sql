-- 부분 일치 검색용. 한국어 형태소 분석 없이 trigram 인덱스로 ILIKE를 빠르게 한다
create extension if not exists pg_trgm;

create index posts_title_trgm_idx on posts using gin (title gin_trgm_ops);
create index posts_body_trgm_idx on posts using gin (body gin_trgm_ops);
create index tags_name_trgm_idx on tags using gin (name gin_trgm_ops);
create index wiki_documents_title_trgm_idx on wiki_documents using gin (title gin_trgm_ops);
create index wiki_revisions_body_trgm_idx on wiki_revisions using gin (body gin_trgm_ops);

create table search_logs (
    id bigserial primary key,
    query varchar(100) not null,
    result_count int not null,
    created_at timestamptz not null default now()
);

-- 운영 화면의 결과 없는 검색어 조회용
create index search_logs_empty_idx on search_logs (created_at desc) where result_count = 0;
