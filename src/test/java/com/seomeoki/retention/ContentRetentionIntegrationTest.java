package com.seomeoki.retention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Object;

@org.springframework.test.context.TestPropertySource(properties = "app.retention.enabled=true")
class ContentRetentionIntegrationTest extends IntegrationTest {

    private static final String RECIPE = """
            {"type":"RECIPE","title":"%s","topicId":3,"tools":[{"toolId":2,"modelName":"Sonnet"}],
             "recipe":{"summary":"s","difficulty":"BEGINNER","prompt":"p","resultText":"r"%s}}
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ContentRetention retention;

    @MockitoBean
    S3Client storage;

    @Test
    void oldDeletedPostIsRemovedWithEverythingThatPointsAtIt() throws Exception {
        Long a = member();
        Long b = member();
        Long recipe = create(a, RECIPE.formatted("원본", ""));
        Long derived = create(a, RECIPE.formatted("고쳐 쓴 레시피", ",\"sourceRecipeId\":" + recipe));
        Long result = create(b, "{\"type\":\"RESULT\",\"body\":\"결과 https://example.com/r\",\"usedRecipeId\":" + recipe + "}");
        mvc.perform(put("/api/v1/posts/" + recipe + "/like").with(login(b)).with(csrf()));
        mvc.perform(put("/api/v1/posts/" + recipe + "/save").with(login(b)).with(csrf()));
        mvc.perform(json(post("/api/v1/posts/" + recipe + "/tried"), b, "{\"success\":true}"));
        mvc.perform(post("/api/v1/posts/" + recipe + "/copy").with(csrf()));
        Long comment = id(mvc.perform(json(post("/api/v1/posts/" + recipe + "/comments"), b, "{\"body\":\"댓글\"}"))
                .andReturn().getResponse().getContentAsString());
        mvc.perform(json(post("/api/v1/posts/" + recipe + "/comments"), a,
                "{\"body\":\"답글\",\"parentId\":" + comment + "}"));
        jdbc.sql("insert into post_images (post_id, url, sort_order) values (?, 'http://x/images/1/a.png', 0)")
                .param(recipe).update();
        Long doc = jdbc.sql("""
                insert into wiki_documents (slug, title, kind) values (?, '근거 문서', 'TOOL') returning id
                """).param("retention-" + UUID.randomUUID()).query(Long.class).single();
        jdbc.sql("insert into wiki_sources (document_id, post_id) values (?, ?)").params(doc, recipe).update();
        Long recent = create(a, "{\"type\":\"STORY\",\"body\":\"최근에 지운 글\"}");
        Long alive = create(a, "{\"type\":\"STORY\",\"body\":\"살아 있는 글\"}");

        mvc.perform(delete("/api/v1/posts/" + recipe).with(login(a)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/posts/" + recent).with(login(a)).with(csrf())).andExpect(status().isNoContent());
        jdbc.sql("update posts set deleted_at = now() - interval '31 days', updated_at = now() - interval '40 days' where id = ?")
                .param(recipe).update();
        jdbc.sql("update posts set created_at = now() - interval '400 days' where id = ?").param(alive).update();

        assertThat(retention.purgeDeletedPosts(Instant.now().minus(Duration.ofDays(30)))).isEqualTo(1);

        assertThat(count("posts where id = " + recipe)).isZero();
        for (String table : List.of("likes where post_id", "saves where post_id", "tried where recipe_post_id",
                "copy_events where recipe_post_id", "post_tags where post_id", "post_images where post_id",
                "post_tools where post_id", "wiki_sources where post_id", "recipe_details where post_id",
                "comments where target_type = 'POST' and target_id")) {
            assertThat(count(table + " = " + recipe)).as(table).isZero();
        }
        assertThat(jdbc.sql("select used_recipe_id from posts where id = ?").param(result).query(Long.class).optional())
                .isEmpty();
        assertThat(jdbc.sql("select source_recipe_id from recipe_details where post_id = ?").param(derived)
                .query(Long.class).optional()).isEmpty();
        assertThat(count("posts where id in (" + recent + "," + alive + "," + result + "," + derived + ")")).isEqualTo(4);
    }

    @Test
    void oldDeletedCommentsAreRemovedOrEmptiedWhenRepliesRemain() throws Exception {
        Long a = member();
        Long b = member();
        Long story = create(a, "{\"type\":\"STORY\",\"body\":\"글\"}");
        Long lonely = comment(b, story, null, "혼자 남은 댓글");
        Long parent = comment(b, story, null, "답글 달린 댓글");
        comment(a, story, parent, "살아 있는 답글");
        Long recent = comment(b, story, null, "최근에 지운 댓글");
        for (Long c : List.of(lonely, parent, recent)) {
            mvc.perform(delete("/api/v1/comments/" + c).with(login(b)).with(csrf())).andExpect(status().isNoContent());
        }
        jdbc.sql("update comments set deleted_at = now() - interval '31 days' where id in (?, ?)").params(lonely, parent)
                .update();

        assertThat(retention.purgeDeletedComments(Instant.now().minus(Duration.ofDays(30)))).isEqualTo(1);

        assertThat(count("comments where id = " + lonely)).isZero();
        assertThat(jdbc.sql("select body from comments where id = ?").param(parent).query(String.class).single()).isEmpty();
        assertThat(jdbc.sql("select body from comments where id = ?").param(recent).query(String.class).single())
                .isEqualTo("최근에 지운 댓글");
    }

    @Test
    void searchLogsReportsAndUnonboardedAccountsFollowTheirPeriods() {
        String key = UUID.randomUUID().toString();
        jdbc.sql("insert into search_logs (query, result_count, created_at) values (?, 0, now() - interval '366 days')")
                .param(key + "old").update();
        jdbc.sql("insert into search_logs (query, result_count) values (?, 0)").param(key + "new").update();
        assertThat(retention.purgeSearchLogs(Instant.now().minus(Duration.ofDays(365)))).isPositive();
        assertThat(count("search_logs where query = '" + key + "old'")).isZero();
        assertThat(count("search_logs where query = '" + key + "new'")).isEqualTo(1);

        Long reporter = member();
        String insert = """
                insert into reports (reporter_id, target_type, target_id, reason, status, handled_at)
                values (?, 'POST', ?, 'AD', ?, now() - make_interval(days => ?)) returning id
                """;
        Long handledOld = jdbc.sql(insert).params(reporter, 1, "RESOLVED", 366).query(Long.class).single();
        Long handledNew = jdbc.sql(insert).params(reporter, 2, "RESOLVED", 10).query(Long.class).single();
        Long pendingOld = jdbc.sql(insert.replace("now() - make_interval(days => ?)", "null"))
                .params(reporter, 3, "PENDING").query(Long.class).single();
        retention.purgeReports(Instant.now().minus(Duration.ofDays(365)));
        assertThat(count("reports where id = " + handledOld)).isZero();
        assertThat(count("reports where id in (" + handledNew + "," + pendingOld + ")")).isEqualTo(2);

        Long oldUnonboarded = userRepository.save(User.newMember()).getId();
        Long newUnonboarded = userRepository.save(User.newMember()).getId();
        Long oldOnboarded = member();
        jdbc.sql("insert into social_accounts (user_id, provider, provider_user_id) values (?, 'kakao', ?)")
                .params(oldUnonboarded, key).update();
        jdbc.sql("update users set created_at = now() - interval '31 days' where id = ?").param(oldUnonboarded).update();
        retention.purgeUnonboardedUsers(Instant.now().minus(Duration.ofDays(30)));
        assertThat(count("users where id = " + oldUnonboarded)).isZero();
        assertThat(count("social_accounts where user_id = " + oldUnonboarded)).isZero();
        assertThat(count("users where id in (" + newUnonboarded + "," + oldOnboarded + ")")).isEqualTo(2);
    }

    @Test
    void onlyOldUnusedImagesOutsideRecentlyWithdrawnFoldersAreDeleted() throws Exception {
        Long a = member();
        Long withdrawn = member();
        String used = "images/" + a + "/" + UUID.randomUUID() + ".png";
        String inBody = "images/" + a + "/" + UUID.randomUUID() + ".jpg";
        String orphan = "images/" + a + "/" + UUID.randomUUID() + ".gif";
        String fresh = "images/" + a + "/" + UUID.randomUUID() + ".webp";
        String keptForWithdrawn = "images/" + withdrawn + "/" + UUID.randomUUID() + ".png";
        Long story = create(a, "{\"type\":\"STORY\",\"body\":\"본문 사진 http://x/seomeoki/" + inBody + "\"}");
        jdbc.sql("insert into post_images (post_id, url, sort_order) values (?, ?, 0)")
                .params(story, "http://x/seomeoki/" + used).update();
        jdbc.sql("update users set status = 'WITHDRAWN', withdrawn_at = now() - interval '5 days' where id = ?")
                .param(withdrawn).update();
        Instant old = Instant.now().minus(Duration.ofDays(3));
        doCallRealMethod().when(storage).listObjectsV2Paginator(any(ListObjectsV2Request.class));
        when(storage.listObjectsV2(any(ListObjectsV2Request.class))).thenReturn(ListObjectsV2Response.builder()
                .contents(object(used, old), object(inBody, old), object(orphan, old), object(fresh, Instant.now()),
                        object(keptForWithdrawn, old))
                .isTruncated(false).build());

        int deleted = retention.purgeOrphanImages(Instant.now().minus(Duration.ofDays(1)),
                Instant.now().minus(Duration.ofDays(30)));

        assertThat(deleted).isEqualTo(1);
        verify(storage).deleteObject(DeleteObjectRequest.builder().bucket("seomeoki").key(orphan).build());
        for (String keep : List.of(used, inBody, fresh, keptForWithdrawn)) {
            verify(storage, never()).deleteObject(DeleteObjectRequest.builder().bucket("seomeoki").key(keep).build());
        }
    }

    @Test
    void accountThatFinishedOnboardingAfterListingIsKept() {
        Long late = userRepository.save(User.newMember()).getId();
        jdbc.sql("update users set created_at = now() - interval '31 days' where id = ?").param(late).update();
        jdbc.sql("update users set nickname = ?, onboarded_at = now() where id = ?")
                .params("늦은온보딩" + late, late).update();

        assertThat(retention.deleteUnonboardedUser(late, Instant.now().minus(Duration.ofDays(30)))).isFalse();
        assertThat(count("users where id = " + late)).isEqualTo(1);
    }

    @Test
    void imageAttachedAfterListingIsKept() throws Exception {
        Long a = member();
        String key = "images/" + a + "/" + UUID.randomUUID() + ".png";
        jdbc.sql("update users set profile_image_url = ? where id = ?").params("http://x/seomeoki/" + key, a).update();

        assertThat(retention.deleteIfUnused(key)).isFalse();
        verify(storage, never()).deleteObject(DeleteObjectRequest.builder().bucket("seomeoki").key(key).build());
    }

    private static S3Object object(String key, Instant modified) {
        return S3Object.builder().key(key).lastModified(modified).build();
    }

    // 새 회원 글 수 제한에 걸리지 않게 가입한 지 오래된 회원으로 만든다
    private Long member() {
        Long id = userRepository.save(onboardedMember()).getId();
        jdbc.sql("update users set created_at = now() - interval '60 days' where id = ?").param(id).update();
        return id;
    }

    private Long create(Long userId, String body) throws Exception {
        return id(mvc.perform(json(post("/api/v1/posts"), userId, body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
    }

    private Long comment(Long userId, Long postId, Long parentId, String body) throws Exception {
        String json = "{\"body\":\"" + body + "\"" + (parentId == null ? "" : ",\"parentId\":" + parentId) + "}";
        return id(mvc.perform(json(post("/api/v1/posts/" + postId + "/comments"), userId, json))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private long count(String from) {
        return jdbc.sql("select count(*) from " + from).query(Long.class).single();
    }

    private static Long id(String json) {
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, Long userId, String body) {
        return req.with(login(userId)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
