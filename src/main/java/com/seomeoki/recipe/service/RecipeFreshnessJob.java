package com.seomeoki.recipe.service;

import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.service.NotificationService;
import com.seomeoki.recipe.config.RecipeFreshnessProperties;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// 매일 새벽 확인 날짜가 오래된 레시피를 다시 확인 필요로 바꾼다
@Component
@RequiredArgsConstructor
public class RecipeFreshnessJob {

    private static final Logger log = LoggerFactory.getLogger(RecipeFreshnessJob.class);

    private final JdbcClient jdbc;
    private final RecipeFreshnessProperties props;
    private final NotificationService notificationService;

    public record StaleRecipe(Long postId, Long authorId) {
    }

    // 정상에서 넘어가는 순간에만 바꾸므로 같은 레시피를 다시 확인하기 전까지 한 번만 걸린다.
    // 이미 지금은 안 될 수 있음이면 그대로 둔다
    @Scheduled(cron = "${app.recipe-freshness.cron}", zone = "Asia/Seoul")
    @Transactional
    public List<StaleRecipe> markStale() {
        List<StaleRecipe> stale = jdbc.sql("""
                        update recipe_details r set stale_status = 'NEEDS_RECHECK'
                        from posts p
                        where p.id = r.post_id and p.status = 'PUBLISHED'
                          and r.stale_status = 'NORMAL'
                          and r.verified_at < now() - make_interval(secs => :seconds)
                        returning r.post_id, p.author_id
                        """)
                .param("seconds", props.staleAfter().toSeconds())
                .query((rs, i) -> new StaleRecipe(rs.getLong("post_id"), rs.getLong("author_id")))
                .list();
        log.info("다시 확인 필요로 바꾼 레시피 {}개", stale.size());
        stale.forEach(r -> notificationService.notify(r.authorId(), NotificationType.RECHECK_REQUEST, null,
                NotificationTargetType.POST, r.postId()));
        return stale;
    }
}
