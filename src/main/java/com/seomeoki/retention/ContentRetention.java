package com.seomeoki.retention;

import com.seomeoki.file.config.StorageProperties;
import com.seomeoki.file.service.FileService;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.S3Object;

// 보유 기간이 지난 자료를 영구 삭제한다. app.retention.enabled가 true일 때만 만들어진다
// 항목마다 따로 처리해서 한 항목이 실패해도 나머지는 계속 지운다
@Component
@ConditionalOnProperty(name = "app.retention.enabled", havingValue = "true")
@EnableConfigurationProperties(RetentionProperties.class)
public class ContentRetention {

    private static final Logger log = LoggerFactory.getLogger(ContentRetention.class);
    private static final Pattern IMAGE_KEY = Pattern.compile(
            "images/([0-9]+)/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg|webp|gif)");
    private static final int BATCH = 200;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final S3Client storage;
    private final StorageProperties storageProps;
    private final RetentionProperties props;
    private final FileService files;

    public ContentRetention(JdbcClient jdbc, TransactionTemplate tx, S3Client storage,
            StorageProperties storageProps, RetentionProperties props, FileService files) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.storage = storage;
        this.storageProps = storageProps;
        this.props = props;
        this.files = files;
    }

    @Scheduled(cron = "${app.retention.cron:0 30 4 * * *}")
    public void purge() {
        Instant now = Instant.now();
        run("삭제된 글", () -> purgeDeletedPosts(now.minus(props.deletedContent())));
        run("삭제된 댓글", () -> purgeDeletedComments(now.minus(props.deletedContent())));
        run("검색 기록", () -> purgeSearchLogs(now.minus(props.searchLogs())));
        run("처리된 신고", () -> purgeReports(now.minus(props.reports())));
        run("온보딩 안 한 계정", () -> purgeUnonboardedUsers(now.minus(props.unonboardedUsers())));
        run("연결 없는 이미지", () -> purgeOrphanImages(now.minus(props.orphanImages()),
                now.minus(props.deletedContent())));
    }

    private void run(String name, java.util.function.IntSupplier job) {
        try {
            log.info("보유 기간 정리 {} {}건", name, job.getAsInt());
        } catch (RuntimeException e) {
            log.error("보유 기간 정리 실패 {}", name, e);
        }
    }

    // 글을 참조하는 행을 먼저 지우거나 연결을 끊고 글을 지운다. 첨부 이미지 객체는 연결이 사라진 뒤 이미지 정리가 지운다
    int purgeDeletedPosts(Instant cutoff) {
        int total = 0;
        while (true) {
            Integer done = tx.execute(status -> {
                List<Long> ids = jdbc.sql("""
                        select id from posts where status = 'DELETED' and deleted_at < :cutoff
                        order by id limit :limit for update skip locked
                        """).param("cutoff", java.sql.Timestamp.from(cutoff)).param("limit", BATCH)
                        .query(Long.class).list();
                if (ids.isEmpty()) {
                    return 0;
                }
                for (String sql : List.of(
                        "update posts set used_recipe_id = null where used_recipe_id in (:ids)",
                        "update recipe_details set source_recipe_id = null where source_recipe_id in (:ids)",
                        "update posts set accepted_comment_id = null where id in (:ids)",
                        "delete from upvotes where target_type = 'COMMENT' and target_id in (select id from comments where target_type = 'POST' and target_id in (:ids))",
                        "delete from upvotes where target_type = 'POST' and target_id in (:ids)",
                        "delete from comments where target_type = 'POST' and target_id in (:ids)",
                        "delete from likes where post_id in (:ids)",
                        "delete from saves where post_id in (:ids)",
                        "delete from tried where recipe_post_id in (:ids)",
                        "delete from copy_events where recipe_post_id in (:ids)",
                        "delete from post_tags where post_id in (:ids)",
                        "delete from post_images where post_id in (:ids)",
                        "delete from post_tools where post_id in (:ids)",
                        "delete from wiki_sources where post_id in (:ids)",
                        "delete from recipe_details where post_id in (:ids)",
                        "delete from posts where id in (:ids)")) {
                    jdbc.sql(sql).param("ids", ids).update();
                }
                return ids.size();
            });
            total += done;
            if (done < BATCH) {
                return total;
            }
        }
    }

    // 답글이 남은 삭제 댓글은 자리만 남기고 본문을 비운다
    int purgeDeletedComments(Instant cutoff) {
        java.sql.Timestamp at = java.sql.Timestamp.from(cutoff);
        Integer deleted = tx.execute(status -> {
            jdbc.sql("""
                    update comments c set body = '' where status = 'DELETED' and deleted_at < :cutoff and body <> ''
                    """).param("cutoff", at).update();
            String purgeable = """
                    from comments c where status = 'DELETED' and deleted_at < :cutoff
                      and not exists (select 1 from comments r where r.parent_id = c.id)
                      and not exists (select 1 from posts p where p.accepted_comment_id = c.id)
                    """;
            jdbc.sql("delete from upvotes where target_type = 'COMMENT' and target_id in (select c.id " + purgeable + ")")
                    .param("cutoff", at).update();
            return jdbc.sql("delete " + purgeable).param("cutoff", at).update();
        });
        return deleted == null ? 0 : deleted;
    }

    int purgeSearchLogs(Instant cutoff) {
        return jdbc.sql("delete from search_logs where created_at < :cutoff")
                .param("cutoff", java.sql.Timestamp.from(cutoff)).update();
    }

    int purgeReports(Instant cutoff) {
        return jdbc.sql("delete from reports where status <> 'PENDING' and handled_at < :cutoff")
                .param("cutoff", java.sql.Timestamp.from(cutoff)).update();
    }

    // 온보딩 전에는 글과 반응을 남길 수 없으므로 계정과 로그인 연결만 지운다. 다른 기록이 참조하면 건너뛴다
    int purgeUnonboardedUsers(Instant cutoff) {
        List<Long> ids = jdbc.sql("""
                select id from users where onboarded_at is null and status <> 'WITHDRAWN' and created_at < :cutoff
                """).param("cutoff", java.sql.Timestamp.from(cutoff)).query(Long.class).list();
        int deleted = 0;
        for (Long id : ids) {
            try {
                if (deleteUnonboardedUser(id, cutoff)) {
                    deleted++;
                }
            } catch (RuntimeException e) {
                log.warn("온보딩 안 한 계정 {}은 다른 기록이 참조해 남김: {}", id, e.getMessage());
            }
        }
        return deleted;
    }

    // 계정 행을 잠근 뒤 조건을 다시 확인한다. 그사이 온보딩을 마쳤으면 남긴다
    boolean deleteUnonboardedUser(Long id, Instant cutoff) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            boolean target = jdbc.sql("""
                    select id from users where id = :id and onboarded_at is null and status <> 'WITHDRAWN'
                      and created_at < :cutoff for update
                    """).param("id", id).param("cutoff", java.sql.Timestamp.from(cutoff))
                    .query(Long.class).optional().isPresent();
            if (!target) {
                return false;
            }
            for (String sql : List.of(
                    "delete from spring_session where principal_name = :name",
                    "delete from social_accounts where user_id = :id",
                    "delete from user_topics where user_id = :id",
                    "delete from user_tools where user_id = :id",
                    "delete from notifications where recipient_id = :id or actor_id = :id",
                    "delete from follows where follower_id = :id or followee_id = :id",
                    "delete from image_upload_tickets where owner_id = :id",
                    "delete from users where id = :id")) {
                jdbc.sql(sql).paramSource(java.util.Map.of("id", id, "name", String.valueOf(id))).update();
            }
            return true;
        }));
    }

    // 글, 써봤어요, 프로필, 에이전트, 본문 어디에서도 쓰지 않는 업로드 이미지를 지운다
    // 탈퇴한 지 보유 기간이 안 된 회원의 폴더는 남긴다
    int purgeOrphanImages(Instant uploadedBefore, Instant withdrawnBefore) {
        Set<String> used = new HashSet<>();
        jdbc.sql("""
                select url from post_images
                union all select image_url from tried where image_url is not null
                union all select profile_image_url from users where profile_image_url is not null
                union all select profile_image_url from agents where profile_image_url is not null
                union all select body from posts
                union all select concat_ws(' ', prompt, steps::text, result_text, result_link, troubleshooting,
                                           prerequisites) from recipe_details
                union all select body from comments
                union all select body from wiki_revisions
                """).query(String.class).list().forEach(text -> collectKeys(text, used));
        Set<Long> recentlyWithdrawn = new HashSet<>(jdbc.sql("""
                select id from users where status = 'WITHDRAWN' and withdrawn_at >= :before
                """).param("before", java.sql.Timestamp.from(withdrawnBefore)).query(Long.class).list());
        int deleted = 0;
        var pages = storage.listObjectsV2Paginator(ListObjectsV2Request.builder()
                .bucket(storageProps.bucket()).prefix("images/").build());
        for (S3Object object : pages.contents()) {
            Matcher m = IMAGE_KEY.matcher(object.key());
            if (!m.matches() || used.contains(object.key()) || !object.lastModified().isBefore(uploadedBefore)
                    || recentlyWithdrawn.contains(Long.valueOf(m.group(1)))) {
                continue;
            }
            if (deleteIfUnused(object.key())) {
                deleted++;
            }
        }
        return deleted;
    }

    // 배타 잠금을 잡고 연결을 다시 확인한 뒤 지운다. 연결 중인 트랜잭션이 있으면 이번에는 건너뛴다
    boolean deleteIfUnused(String key) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            if (!files.lockImage(key, false) || isReferenced(key)) {
                return false;
            }
            storage.deleteObject(DeleteObjectRequest.builder().bucket(storageProps.bucket()).key(key).build());
            return true;
        }));
    }

    private boolean isReferenced(String key) {
        return Boolean.TRUE.equals(jdbc.sql("""
                select exists (select 1 from post_images where url like :p)
                    or exists (select 1 from tried where image_url like :p)
                    or exists (select 1 from users where profile_image_url like :p)
                    or exists (select 1 from agents where profile_image_url like :p)
                    or exists (select 1 from posts where body like :p)
                    or exists (select 1 from recipe_details where concat_ws(' ', prompt, steps::text, result_text,
                               result_link, troubleshooting, prerequisites) like :p)
                    or exists (select 1 from comments where body like :p)
                    or exists (select 1 from wiki_revisions where body like :p)
                """).param("p", "%" + key + "%").query(Boolean.class).single());
    }

    private static void collectKeys(String text, Set<String> keys) {
        if (text == null) {
            return;
        }
        Matcher m = Pattern.compile("images/[0-9]+/[0-9a-f-]{36}\\.(png|jpg|webp|gif)").matcher(text);
        while (m.find()) {
            keys.add(m.group());
        }
    }
}
