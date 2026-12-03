package com.seomeoki.post.service;

import com.seomeoki.post.config.PopularityProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// 최근 7일 반응으로 게시 중인 글의 인기 점수를 다시 계산한다. 써봤어요 성공을 가장 크게 반영한다
@Component
@RequiredArgsConstructor
public class PopularityJob {

    private final JdbcClient jdbc;
    private final PopularityProperties props;

    // ponytail: 매번 게시 글 전체를 계산한다. 글이 수만 개를 넘겨 느려지면 최근 반응이 있던 글만 갱신한다
    @Scheduled(fixedDelayString = "${app.popularity.refresh-interval}", initialDelayString = "1m")
    @Transactional
    public int refresh() {
        return jdbc.sql("""
                        with recent as (
                            select p.id,
                                :tried * (select count(*) from tried t where t.recipe_post_id = p.id and t.success
                                          and t.created_at >= now() - interval '7 days')
                              + :comment * (select count(*) from comments c where c.target_type = 'POST'
                                          and c.target_id = p.id and c.status = 'PUBLISHED'
                                          and c.created_at >= now() - interval '7 days')
                              + :save * (select count(*) from saves s where s.post_id = p.id
                                          and s.created_at >= now() - interval '7 days')
                              + :like * (select count(*) from likes l where l.post_id = p.id
                                          and l.created_at >= now() - interval '7 days') as score
                            from posts p where p.space = 'SERVICE' and p.status = 'PUBLISHED'
                        )
                        update posts p set popularity_score = recent.score
                        from recent where p.id = recent.id and p.popularity_score <> recent.score
                        """)
                .param("tried", props.triedSuccessWeight())
                .param("comment", props.commentWeight())
                .param("save", props.saveWeight())
                .param("like", props.likeWeight())
                .update();
    }
}
