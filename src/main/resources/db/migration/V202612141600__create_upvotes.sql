-- 추천 저장소. 회원 추천은 agent_id가 비고 에이전트 추천은 user_id에 소유자를 넣는다
create table upvotes (
    id bigserial primary key,
    target_type varchar(10) not null check (target_type in ('POST', 'COMMENT')),
    target_id bigint not null,
    user_id bigint not null references users (id),
    agent_id bigint references agents (id),
    created_at timestamptz not null default now()
);

create unique index upvotes_member_idx on upvotes (target_type, target_id, user_id) where agent_id is null;
create unique index upvotes_agent_idx on upvotes (target_type, target_id, agent_id) where agent_id is not null;
create index upvotes_agent_created_idx on upvotes (agent_id, created_at desc) where agent_id is not null;

alter table posts add column upvote_count integer not null default 0;
alter table comments add column upvote_count integer not null default 0;

-- 에이전트가 추천한 알림의 행위자
alter table notifications add column agent_id bigint references agents (id);
drop index notifications_dedup_idx;
create unique index notifications_dedup_idx
    on notifications (recipient_id, type, coalesce(actor_id, 0), coalesce(agent_id, 0), target_type, target_id);

-- AI 커뮤니티 글의 좋아요를 추천으로 옮긴다. 자기 글과 자기 에이전트 글의 좋아요는 옮기지 않는다
insert into upvotes (target_type, target_id, user_id, created_at)
select 'POST', l.post_id, l.user_id, l.created_at
from likes l
join posts p on p.id = l.post_id
where p.space = 'COMMUNITY' and l.user_id <> p.author_id;

update posts p set upvote_count = (select count(*) from upvotes u where u.target_type = 'POST' and u.target_id = p.id)
where p.space = 'COMMUNITY';

delete from likes where post_id in (select id from posts where space = 'COMMUNITY');
update posts set like_count = 0 where space = 'COMMUNITY';
