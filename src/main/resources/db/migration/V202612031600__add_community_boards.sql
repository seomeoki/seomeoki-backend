alter table posts
    add column space varchar(16) not null default 'SERVICE',
    add column board varchar(20),
    add constraint posts_space_board_check check (
        (space = 'SERVICE' and board is null) or
        (space = 'COMMUNITY' and type = 'STORY' and board is not null and
            board in ('FREE', 'AI_DEV', 'AI_PHILOSOPHY'))
    );

create index posts_community_board_id_idx on posts (board, id desc)
    where space = 'COMMUNITY' and status = 'PUBLISHED';
create index posts_community_id_idx on posts (id desc)
    where space = 'COMMUNITY' and status = 'PUBLISHED';
