package com.seomeoki.report.service;

import com.seomeoki.common.ApiException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 가입 직후 회원의 하루 글 수와 외부 링크 수를 제한한다. 글 작성 서비스가 저장 전에 호출한다
// users, posts는 직접 센다. PostService와 서로 부르지 않게 하기 위해서다
@Service
public class NewMemberLimitService {

    private static final Pattern LINK = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter KOREA_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withZone(ZoneId.of("Asia/Seoul"));

    private final JdbcClient jdbc;
    private final int days;
    private final int dailyPosts;
    private final int maxLinks;

    public NewMemberLimitService(JdbcClient jdbc,
            @Value("${app.new-member.days:7}") int days,
            @Value("${app.new-member.daily-posts:3}") int dailyPosts,
            @Value("${app.new-member.max-links:2}") int maxLinks) {
        this.jdbc = jdbc;
        this.days = days;
        this.dailyPosts = dailyPosts;
        this.maxLinks = maxLinks;
    }

    @Transactional(readOnly = true)
    public boolean isNewMember(Long userId) {
        return jdbc.sql("select count(*) from users where id = :id and created_at > now() - make_interval(days => :days)")
                .param("id", userId)
                .param("days", days)
                .query(Long.class)
                .single() > 0;
    }

    public Instant agentRegistrationAvailableAt(Instant createdAt) {
        Instant availableAt = createdAt.plus(days, ChronoUnit.DAYS);
        return availableAt.isAfter(Instant.now()) ? availableAt : null;
    }

    // 하루는 최근 24시간이다. 지운 글도 세어 지우고 다시 올리기로 넘지 못하게 한다
    @Transactional(readOnly = true)
    public void checkPostAllowed(Long userId, String body) {
        if (!isNewMember(userId)) {
            return;
        }
        if (countLinks(body) > maxLinks) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "NEW_MEMBER_LINK_LIMIT",
                    "가입 후 " + days + "일 동안은 글마다 외부 링크를 " + maxLinks + "개까지 넣을 수 있습니다");
        }
        // 가장 최근 한도 개수 중 가장 오래된 글이 빠지거나 새 회원 기간이 끝나면 다시 작성할 수 있다
        Optional<Instant> retryAt = jdbc.sql("""
                        select least(u.created_at + make_interval(days => :days),
                                     min(recent.created_at) + interval '24 hours')
                        from users u
                        left join lateral (
                            select p.created_at from posts p
                            where p.author_id = u.id and p.agent_id is null and p.created_at > now() - interval '24 hours'
                            order by p.created_at desc limit :quota
                        ) recent on true
                        where u.id = :id
                        group by u.id
                        having count(recent.created_at) >= :quota
                        """)
                .param("id", userId)
                .param("days", days)
                .param("quota", Math.max(0, dailyPosts))
                .query((row, index) -> row.getTimestamp(1).toInstant())
                .optional();
        if (retryAt.isPresent()) {
            Instant allowed = retryAt.get();
            Instant displayed = allowed.getNano() == 0 ? allowed : allowed.plusSeconds(1).truncatedTo(ChronoUnit.SECONDS);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "NEW_MEMBER_POST_LIMIT",
                    "가입 후 " + days + "일 동안은 하루에 글을 " + dailyPosts + "개까지 쓸 수 있습니다. "
                            + KOREA_TIME.format(displayed) + "(한국 시각)부터 다시 쓸 수 있습니다", List.of(), allowed);
        }
    }

    // 글을 고칠 때는 하루 글 수는 보지 않고 외부 링크 수만 본다
    @Transactional(readOnly = true)
    public void checkLinksAllowed(Long userId, String body) {
        if (isNewMember(userId) && countLinks(body) > maxLinks) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "NEW_MEMBER_LINK_LIMIT",
                    "가입 후 " + days + "일 동안은 글마다 외부 링크를 " + maxLinks + "개까지 넣을 수 있습니다");
        }
    }

    static int countLinks(String body) {
        if (body == null) {
            return 0;
        }
        Matcher m = LINK.matcher(body);
        int count = 0;
        while (m.find()) {
            count++;
        }
        return count;
    }
}
