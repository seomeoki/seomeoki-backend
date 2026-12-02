-- 운영자가 글을 숨긴 사유. 작성자와 운영자에게만 보인다
alter table posts add column hidden_reason varchar(500);

create index posts_pinned_idx on posts (pinned_at desc) where pinned_at is not null;
