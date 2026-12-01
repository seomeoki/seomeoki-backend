-- 최근 7일 반응으로 예약 작업이 다시 계산하는 인기 점수
alter table posts add column popularity_score int not null default 0;

create index posts_popular_idx on posts (status, popularity_score desc, id desc);

-- 주제 테이블이 생겼으므로 글의 주제에 외래 키를 건다
alter table posts add constraint posts_topic_fk foreign key (topic_id) references topics (id);
