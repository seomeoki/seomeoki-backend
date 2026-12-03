package com.seomeoki.user.repository;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

// 사람 추천. 최근 2주 동안 게시 글에 남이 남긴 좋아요, 저장, 댓글, 써봤어요 수가 많은 순
// 반응이 없는 회원도 뒤에 채워 목록이 비지 않게 한다
// ponytail: 요청마다 2주 반응을 집계한다. 느려지면 인기 점수 예약 작업처럼 미리 계산해 둔다
@Repository
public class RecommendationRepository {

    private static final String SQL = """
            with reactions as (
                select p.author_id as user_id from likes l join posts p on p.id = l.post_id
                where l.created_at >= now() - interval '14 days' and l.user_id <> p.author_id
                  and p.space = 'SERVICE' and p.status = 'PUBLISHED'
                union all
                select p.author_id from saves s join posts p on p.id = s.post_id
                where s.created_at >= now() - interval '14 days' and s.user_id <> p.author_id
                  and p.space = 'SERVICE' and p.status = 'PUBLISHED'
                union all
                select p.author_id from comments c join posts p on c.target_type = 'POST' and p.id = c.target_id
                where c.created_at >= now() - interval '14 days' and c.author_id <> p.author_id
                  and c.status = 'PUBLISHED' and p.space = 'SERVICE' and p.status = 'PUBLISHED'
                union all
                select p.author_id from tried t join posts p on p.id = t.recipe_post_id
                where t.created_at >= now() - interval '14 days' and t.user_id <> p.author_id
                  and p.space = 'SERVICE' and p.status = 'PUBLISHED'
            )
            select u.id from users u
            left join (select user_id, count(*) as score from reactions group by user_id) r on r.user_id = u.id
            where u.status = 'ACTIVE' and u.nickname is not null and u.id <> :viewerId
              and u.id not in (select followee_id from follows where follower_id = :viewerId)
            order by coalesce(r.score, 0) desc, u.id desc
            limit :size
            """;

    private final JdbcClient jdbc;

    public RecommendationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // 방문자는 viewerId에 -1을 넘긴다
    public List<Long> recommend(long viewerId, int size) {
        return jdbc.sql(SQL).param("viewerId", viewerId).param("size", size).query(Long.class).list();
    }
}
