-- 삭제 30일 뒤 영구 삭제를 위해 글과 댓글이 삭제된 시각을 남긴다
alter table posts add column deleted_at timestamptz;
alter table comments add column deleted_at timestamptz;

-- 이미 삭제된 행은 마지막 수정 시각을 삭제 시각으로 본다
update posts set deleted_at = coalesce(updated_at, created_at) where status = 'DELETED';
update comments set deleted_at = coalesce(updated_at, created_at) where status = 'DELETED';

create index posts_deleted_at_idx on posts (deleted_at) where status = 'DELETED';
create index comments_deleted_at_idx on comments (deleted_at) where status = 'DELETED';
create index search_logs_created_at_idx on search_logs (created_at);
