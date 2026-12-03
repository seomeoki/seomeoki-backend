package com.seomeoki.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.ApiException;
import com.seomeoki.report.service.NewMemberLimitService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserRole;
import com.seomeoki.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class ReportIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    NewMemberLimitService newMemberLimitService;

    @Test
    void reportAndDuplicate() throws Exception {
        Long author = newUser(UserRole.MEMBER);
        Long reporter = newUser(UserRole.MEMBER);
        Long postId = newPost(author);

        report(reporter, "POST", postId, "AD").andExpect(status().isCreated()).andExpect(jsonPath("$.id").exists());
        report(reporter, "POST", postId, "OTHER")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_DUPLICATE"));
        report(author, "POST", postId, "AD").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_SELF"));
        report(reporter, "POST", 999999L, "AD").andExpect(status().isNotFound());
        report(reporter, "COMMENT", 999999L, "AD").andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/reports").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"POST\",\"targetId\":1,\"reason\":\"AD\"}"))
                .andExpect(status().isUnauthorized());
        report(reporter, "POST", postId, "WRONG").andExpect(status().isBadRequest());
    }

    @Test
    void adminListPutsUrgentReasonsFirst() throws Exception {
        Long author = newUser(UserRole.MEMBER);
        Long admin = newUser(UserRole.ADMIN);
        Long a = newUser(UserRole.MEMBER);
        Long b = newUser(UserRole.MEMBER);
        Long c = newUser(UserRole.MEMBER);
        Long postId = newPost(author);
        jdbc.update("update reports set status = 'RESOLVED' where status = 'PENDING'");
        report(a, "POST", postId, "AD");
        report(b, "POST", postId, "PRIVACY");
        report(c, "USER", author, "ABUSE");

        String body = mvc.perform(get("/api/v1/admin/reports").param("size", "2").with(login(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].reason").value("PRIVACY"))
                .andExpect(jsonPath("$.items[0].urgent").value(true))
                .andExpect(jsonPath("$.items[0].targetTitle").value("신고 대상 글"))
                .andExpect(jsonPath("$.items[1].reason").value("ABUSE"))
                .andReturn().getResponse().getContentAsString();
        String cursor = com.jayway.jsonpath.JsonPath.read(body, "$.nextCursor");
        mvc.perform(get("/api/v1/admin/reports").param("size", "2").param("cursor", cursor).with(login(admin)))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].reason").value("AD"));
        mvc.perform(get("/api/v1/admin/reports").param("cursor", "x").with(login(admin)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/reports").with(login(a))).andExpect(status().isForbidden());
    }

    @Test
    void otherReportNeedsDetailBeforeItCanBeSaved() throws Exception {
        Long author = newUser(UserRole.MEMBER);
        Long reporter = newUser(UserRole.MEMBER);
        Long postId = newPost(author);
        String request = "{\"targetType\":\"POST\",\"targetId\":%d,\"reason\":\"OTHER\"%s}";
        for (String detail : List.of("", ",\"detail\":null", ",\"detail\":\"\"", ",\"detail\":\"  \\t\"")) {
            mvc.perform(post("/api/v1/reports").with(login(reporter)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                            .content(request.formatted(postId, detail)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("detail"));
        }
        report(reporter, "POST", postId, "OTHER").andExpect(status().isCreated());
        mvc.perform(post("/api/v1/reports").with(login(reporter)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"USER\",\"targetId\":" + author + ",\"reason\":\"AD\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void hideClosesAllPendingReportsAndNotifiesAuthorWithReason() throws Exception {
        Long author = newUser(UserRole.MEMBER);
        Long admin = newUser(UserRole.ADMIN);
        Long a = newUser(UserRole.MEMBER);
        Long b = newUser(UserRole.MEMBER);
        Long postId = newPost(author);
        Long first = reportId(report(a, "POST", postId, "AD"));
        reportId(report(b, "POST", postId, "COPYRIGHT"));

        handle(admin, first, "HIDE", "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_REASON_REQUIRED"));
        handle(admin, first, "HIDE", "광고 글").andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("select status from posts where id = ?", String.class, postId))
                .isEqualTo("HIDDEN");
        assertThat(jdbc.queryForObject("select count(*) from reports where target_id = ? and target_type = 'POST'"
                + " and status = 'RESOLVED' and action = 'HIDE' and handled_by = ?", Long.class, postId, admin))
                .isEqualTo(2);
        mvc.perform(get("/api/v1/notifications").with(login(author)))
                .andExpect(jsonPath("$.items[0].type").value("REPORT_ACTION"))
                .andExpect(jsonPath("$.items[0].targetId").value(postId))
                .andExpect(jsonPath("$.items[0].message").value("숨김. 사유: 광고 글"));
        handle(admin, first, "DELETE", "다시").andExpect(status().isConflict());
    }

    @Test
    void commentReportLinksUseTheCurrentParentAddress() throws Exception {
        Long admin = newUser(UserRole.ADMIN);
        Long author = newUser(UserRole.MEMBER);
        Long reporter = newUser(UserRole.MEMBER);
        Long post = newPost(author);
        String slug = "wiki-" + UUID.randomUUID().toString().substring(0, 8);
        Long wiki = jdbc.queryForObject("insert into wiki_documents (slug, title, kind) values (?, ?, 'TERM') returning id",
                Long.class, slug, slug);
        Long postComment = reportedComment(author, reporter, "POST", post);
        Long wikiComment = reportedComment(author, reporter, "WIKI", wiki);
        String list = "/api/v1/admin/reports";
        String initial = mvc.perform(get(list).with(login(admin)).param("size", "50"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(commentPath(initial, postComment)).isEqualTo("/posts/" + post + "#comment-" + postComment);
        assertThat(commentPath(initial, wikiComment)).isEqualTo("/wiki/" + slug + "#comment-" + wikiComment);
        jdbc.update("update posts set status = 'DELETED' where id = ?", post);
        jdbc.update("update wiki_documents set slug = ? where id = ?", slug + "-1", wiki);
        String json = mvc.perform(get(list).with(login(admin)).param("size", "50"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(commentPath(json, postComment)).isNull();
        assertThat(commentPath(json, wikiComment)).isEqualTo("/wiki/" + slug + "-1#comment-" + wikiComment);
    }

    private static String commentPath(String json, long commentId) {
        List<Map<String, Object>> items = JsonPath.read(json, "$.items");
        Map<String, Object> report = items.stream().filter(item -> "COMMENT".equals(item.get("targetType"))
                && ((Number) item.get("targetId")).longValue() == commentId).findFirst().orElseThrow();
        return (String) report.get("targetPath");
    }

    private Long reportedComment(Long author, Long reporter, String type, Long target) throws Exception {
        Long id = jdbc.queryForObject("insert into comments (target_type, target_id, author_id, body, status)"
                + " values (?, ?, ?, '검토 댓글', 'PUBLISHED') returning id", Long.class, type, target, author);
        report(reporter, "COMMENT", id, "ABUSE").andExpect(status().isCreated());
        return id;
    }

    @Test
    void hideReportedCommentAndNotifyCommenter() throws Exception {
        Long postAuthor = newUser(UserRole.MEMBER);
        Long commenter = newUser(UserRole.MEMBER);
        Long admin = newUser(UserRole.ADMIN);
        Long reporter = newUser(UserRole.MEMBER);
        Long postId = newPost(postAuthor);
        Long commentId = jdbc.queryForObject("insert into comments (target_type, target_id, author_id, body, status)"
                + " values ('POST', ?, ?, '비방 댓글입니다', 'PUBLISHED') returning id", Long.class, postId, commenter);
        jdbc.update("update posts set comment_count = 1 where id = ?", postId);

        report(commenter, "COMMENT", commentId, "ABUSE").andExpect(status().isBadRequest());
        Long reportId = reportId(report(reporter, "COMMENT", commentId, "ABUSE"));
        mvc.perform(get("/api/v1/admin/reports").param("size", "50").with(login(admin)))
                .andExpect(jsonPath("$.items[?(@.id == " + reportId + ")].targetTitle").value("비방 댓글입니다"));

        handle(admin, reportId, "DELETE", "삭제").andExpect(status().isBadRequest());
        handle(admin, reportId, "HIDE", "비방").andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("select status from comments where id = ?", String.class, commentId))
                .isEqualTo("HIDDEN");
        assertThat(jdbc.queryForObject("select comment_count from posts where id = ?", Integer.class, postId))
                .isZero();
        mvc.perform(get("/api/v1/notifications").with(login(commenter)))
                .andExpect(jsonPath("$.items[0].targetType").value("COMMENT"))
                .andExpect(jsonPath("$.items[0].targetId").value(commentId))
                .andExpect(jsonPath("$.items[0].message").value("숨김. 사유: 비방"));
    }

    @Test
    void restrictAuthorAndDismiss() throws Exception {
        Long author = newUser(UserRole.MEMBER);
        Long admin = newUser(UserRole.ADMIN);
        Long a = newUser(UserRole.MEMBER);
        Long postId = newPost(author);
        Long userReport = reportId(report(a, "USER", author, "ABUSE"));
        Long postReport = reportId(report(a, "POST", postId, "OTHER"));

        handle(admin, postReport, "DISMISS", null).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select status from posts where id = ?", String.class, postId))
                .isEqualTo("PUBLISHED");

        handle(admin, userReport, "HIDE", "숨김").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_ACTION_UNSUPPORTED"));
        handle(admin, userReport, "RESTRICT_AUTHOR", "반복 비방").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, author))
                .isEqualTo("RESTRICTED");
        // 제한된 회원도 조치 알림을 읽음 처리할 수 있다
        mvc.perform(post("/api/v1/notifications/read").with(login(author)).with(csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    void currentModerationListsIncludeDirectActionsAndRemoveResolvedItems() throws Exception {
        Long admin = newUser(UserRole.ADMIN);
        Long member = newUser(UserRole.MEMBER);
        Long older = newPost(member);
        Long latest = newPost(member);
        String posts = "/api/v1/admin/posts/hidden";
        String users = "/api/v1/admin/users/restricted";
        for (String path : List.of(posts, users)) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).with(login(member))).andExpect(status().isForbidden());
            mvc.perform(get(path).with(login(admin)).param("cursor", "1"))
                    .andExpect(jsonPath("$.items").isEmpty());
        }
        jdbc.update("update posts set status = 'HIDDEN' where id = ?", older);
        adminPatch(admin, "/posts/" + latest, "{\"status\":\"HIDDEN\",\"reason\":\"검토\"}")
                .andExpect(status().isNoContent());
        mvc.perform(get(posts).with(login(admin)).param("size", "1"))
                .andExpect(jsonPath("$.items[0].id").value(latest))
                .andExpect(jsonPath("$.items[0].hiddenReason").value("검토"))
                .andExpect(jsonPath("$.items[0].hiddenAt").isString())
                .andExpect(jsonPath("$.nextCursor").value(latest.toString()));
        mvc.perform(get(posts).with(login(admin)).param("cursor", latest.toString()).param("size", "1"))
                .andExpect(jsonPath("$.items[0].id").value(older))
                .andExpect(jsonPath("$.items[0].hiddenAt").doesNotExist());
        adminPatch(admin, "/posts/" + latest, "{\"status\":\"PUBLISHED\"}").andExpect(status().isNoContent());
        adminPatch(admin, "/posts/" + older, "{\"status\":\"DELETED\"}").andExpect(status().isNoContent());
        mvc.perform(get(posts).with(login(admin)))
                .andExpect(jsonPath("$.items[?(@.id == " + latest + ")]").isEmpty())
                .andExpect(jsonPath("$.items[?(@.id == " + older + ")]").isEmpty());

        adminPatch(admin, "/users/" + member, "{\"restricted\":true,\"reason\":\"확인\"}")
                .andExpect(status().isNoContent());
        mvc.perform(get(users).with(login(admin)).param("size", "1"))
                .andExpect(jsonPath("$.items[0].id").value(member))
                .andExpect(jsonPath("$.items[0].restrictedReason").value("확인"))
                .andExpect(jsonPath("$.items[0].restrictedAt").isString());
        adminPatch(admin, "/users/" + member, "{\"restricted\":false}").andExpect(status().isNoContent());
        mvc.perform(get(users).with(login(admin)))
                .andExpect(jsonPath("$.items[?(@.id == " + member + ")]").isEmpty());
    }

    @Test
    void adminPostUserWikiAndSearchLogs() throws Exception {
        Long author = newUser(UserRole.MEMBER);
        Long admin = newUser(UserRole.ADMIN);
        Long postId = newPost(author);

        adminPatch(admin, "/posts/" + postId, "{\"pinned\":true}").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select pinned_at is not null from posts where id = ?", Boolean.class, postId))
                .isTrue();
        adminPatch(admin, "/posts/" + postId, "{}").andExpect(status().isBadRequest());
        adminPatch(admin, "/posts/" + postId, "{\"status\":\"DELETED\"}").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select status from posts where id = ?", String.class, postId))
                .isEqualTo("DELETED");

        adminPatch(admin, "/users/" + author, "{\"restricted\":true}").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, author))
                .isEqualTo("RESTRICTED");
        adminPatch(admin, "/users/" + author, "{\"restricted\":false}").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, author))
                .isEqualTo("ACTIVE");

        String slug = "잠금-" + UUID.randomUUID().toString().substring(0, 6);
        jdbc.update("insert into wiki_documents (slug, title, kind, current_revision_no) values (?, ?, 'TERM', 1)",
                slug, slug);
        adminPatch(admin, "/wiki/" + slug, "{\"locked\":true}").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select locked from wiki_documents where slug = ?", Boolean.class, slug))
                .isTrue();
        adminPatch(admin, "/wiki/없는문서", "{\"locked\":true}").andExpect(status().isNotFound());

        String q = "없는말" + UUID.randomUUID().toString().substring(0, 6);
        mvc.perform(get("/api/v1/search").param("q", q));
        mvc.perform(get("/api/v1/search").param("q", q));
        mvc.perform(get("/api/v1/admin/search-logs").with(login(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.query == '" + q + "')].count").value(2));
        adminPatch(author, "/users/" + admin, "{\"restricted\":true}").andExpect(status().isForbidden());
    }

    @Test
    void newMemberLimits() {
        Long fresh = newUser(UserRole.MEMBER);
        Long old = newUser(UserRole.MEMBER);
        jdbc.update("update users set created_at = now() - interval '8 days' where id = ?", old);

        assertThat(newMemberLimitService.isNewMember(fresh)).isTrue();
        assertThat(newMemberLimitService.isNewMember(old)).isFalse();

        assertThatThrownBy(() -> newMemberLimitService.checkPostAllowed(fresh,
                "https://a.com https://b.com https://c.com"))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo("NEW_MEMBER_LINK_LIMIT"));
        newMemberLimitService.checkPostAllowed(fresh, "https://a.com https://b.com");

        for (int i = 0; i < 3; i++) {
            newPost(fresh);
        }
        jdbc.update("update posts set status = 'DELETED' where author_id = ?", fresh);
        assertThatThrownBy(() -> newMemberLimitService.checkPostAllowed(fresh, "본문"))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("NEW_MEMBER_POST_LIMIT");
                    assertThat(e.getStatus().value()).isEqualTo(429);
                });

        for (int i = 0; i < 3; i++) {
            newPost(old);
        }
        newMemberLimitService.checkPostAllowed(old, "https://a.com https://b.com https://c.com");
    }

    @Test
    void postLimitReturnsTheFirstWritableInstantEvenWhenOverQuota() throws Exception {
        Long member = newUser(UserRole.MEMBER);
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        for (long ageHours : List.of(19L, 12L, 8L, 1L)) {
            jdbc.update("update posts set created_at = ?, status = 'DELETED' where id = ?",
                    Timestamp.from(now.minus(Duration.ofHours(ageHours))), newPost(member));
        }
        assertPostRetryAt(member, now.plus(Duration.ofHours(12)));
        Instant membershipEnds = now.plusSeconds(1800);
        jdbc.update("update users set created_at = ? where id = ?",
                Timestamp.from(membershipEnds.minus(Duration.ofDays(7))), member);
        assertPostRetryAt(member, membershipEnds);

        jdbc.update("update users set created_at = ? where id = ?", Timestamp.from(now.minus(Duration.ofDays(8))), member);
        writeStory(member, "다시 작성").andExpect(status().isCreated());
    }

    @Test
    void linkLimitKeepsItsExistingErrorShape() throws Exception {
        Long member = newUser(UserRole.MEMBER);
        writeStory(member, "https://a.example https://b.example https://c.example")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("NEW_MEMBER_LINK_LIMIT"))
                .andExpect(jsonPath("$.retryAt").doesNotHaveJsonPath());
    }

    private void assertPostRetryAt(Long member, Instant expected) throws Exception {
        Instant before = Instant.now();
        var response = writeStory(member, "하루 한도 확인").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("NEW_MEMBER_POST_LIMIT"))
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(jsonPath("$.retryAt").value(expected.toString()))
                .andReturn().getResponse();
        String localTime = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withZone(ZoneId.of("Asia/Seoul")).format(expected);
        assertThat(response.getContentAsString(StandardCharsets.UTF_8)).contains(localTime + "(한국 시각)");
        assertThat(Long.parseLong(response.getHeader("Retry-After"))).isBetween(
                Duration.between(Instant.now(), expected).getSeconds(), Duration.between(before, expected).getSeconds() + 1);
    }

    private ResultActions writeStory(Long author, String body) throws Exception {
        return mvc.perform(post("/api/v1/posts").with(login(author)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"STORY\",\"body\":\"" + body + "\"}"));
    }

    private ResultActions report(Long user, String type, Long id, String reason) throws Exception {
        return mvc.perform(post("/api/v1/reports").with(login(user)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetType\":\"" + type + "\",\"targetId\":" + id + ",\"reason\":\"" + reason
                        + "\",\"detail\":\"설명\"}"));
    }

    private Long reportId(ResultActions created) throws Exception {
        Integer id = com.jayway.jsonpath.JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private ResultActions handle(Long admin, Long reportId, String action, String reason) throws Exception {
        String reasonJson = reason == null ? "null" : "\"" + reason + "\"";
        return adminPatch(admin, "/reports/" + reportId,
                "{\"action\":\"" + action + "\",\"actionReason\":" + reasonJson + "}");
    }

    private ResultActions adminPatch(Long user, String path, String json) throws Exception {
        return mvc.perform(patch("/api/v1/admin" + path).with(login(user)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private Long newPost(Long author) {
        return jdbc.queryForObject("insert into posts (author_id, type, title, body, status)"
                + " values (?, 'TIP', '신고 대상 글', '본문', 'PUBLISHED') returning id", Long.class, author);
    }

    private Long newUser(UserRole role) {
        User user = onboardedMember();
        user.changeRole(role);
        return userRepository.save(user).getId();
    }

    private RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
