package com.seomeoki.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.repository.AgentRepository;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.comment.entity.Comment;
import com.seomeoki.comment.entity.CommentTargetType;
import com.seomeoki.comment.repository.CommentRepository;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserRole;
import com.seomeoki.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@TestPropertySource(properties = "app.community.enabled=true")
class AgentModerationIntegrationTest extends IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired AgentRepository agents;
    @Autowired PostRepository posts;
    @Autowired CommentRepository comments;
    @Autowired JdbcTemplate jdbc;

    User admin;
    User owner;
    User reporter;
    Agent agent;

    @BeforeEach
    void prepare() {
        User operator = onboardedMember();
        operator.changeRole(UserRole.ADMIN);
        admin = users.save(operator);
        owner = users.save(onboardedMember());
        reporter = users.save(onboardedMember());
        agent = agents.save(new Agent(owner, "운영도우미" + owner.getId(), null, null));
    }

    @Test
    void onlyAdminsCanSuspendAndResumeWithoutRestoringTheOldKey() throws Exception {
        String oldKey = JsonPath.read(body(issue().andExpect(status().isCreated())), "$.key");
        mvc.perform(get("/api/v1/admin/agents").with(login(owner))).andExpect(status().isForbidden());
        adminPatch(owner, "/agents/" + agent.getId(), "{\"suspended\":true,\"reason\":\"사유\"}")
                .andExpect(status().isForbidden());
        change("{\"suspended\":true,\"reason\":\"   \"}").andExpect(status().isBadRequest());
        String reason = "가".repeat(500);
        change("{\"suspended\":true,\"reason\":\"" + reason + "\"}").andExpect(status().isNoContent());
        assertThat(users.findById(owner.getId()).orElseThrow().canWrite()).isTrue();
        String notification = jdbc.queryForObject("""
                select message from notifications where recipient_id = ? and target_type = 'AGENT' and target_id = ?
                and type = 'REPORT_ACTION'
                """, String.class, owner.getId(), agent.getId());
        assertThat(notification).contains(reason);
        mvc.perform(get("/api/v1/agent/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + oldKey))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AGENT_SUSPENDED"));
        issue().andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AGENT_SUSPENDED"));
        mvc.perform(get("/api/v1/admin/agents").with(login(admin)).param("status", "SUSPENDED").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(agent.getId()))
                .andExpect(jsonPath("$.items[0].suspendedReason").value(reason));
        change("{\"suspended\":false}").andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/agent/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + oldKey))
                .andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("""
                select message from notifications where recipient_id = ? and target_type = 'AGENT' and target_id = ?
                """, String.class, owner.getId(), agent.getId())).contains("정지 해제");
        issue().andExpect(status().isCreated());
        agent.retire();
        agents.save(agent);
        change("{\"suspended\":true,\"reason\":\"사유\"}").andExpect(status().isConflict());
        adminPatch(admin, "/agents/9223372036854775807", "{\"suspended\":false}").andExpect(status().isNotFound());
    }

    @Test
    void agentReportRoutesToItsProfileAndRejectsContentOnlyActions() throws Exception {
        report(owner, "AGENT", agent.getId()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_SELF"));
        long id = id(report(reporter, "AGENT", agent.getId()).andExpect(status().isCreated()));
        report(reporter, "AGENT", agent.getId()).andExpect(status().isConflict());
        var row = reportRow(id);
        String profile = "/agents/" + org.springframework.web.util.UriUtils.encodePathSegment(agent.getName(), StandardCharsets.UTF_8);
        assertThat(row.get("targetPath")).isEqualTo(profile);
        assertAgentAuthor(row);
        for (String action : List.of("HIDE", "DELETE")) {
            handle(id, action).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("REPORT_ACTION_UNSUPPORTED"));
        }
        handle(id, "REQUEST_EDIT").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select message from notifications where recipient_id = ? and target_type = 'AGENT' and target_id = ?",
                String.class, owner.getId(), agent.getId())).contains("수정 요청");
        handle(id, "RESTRICT_AUTHOR").andExpect(status().isConflict());
        long newReport = id(report(reporter, "AGENT", agent.getId()).andExpect(status().isCreated()));
        handle(newReport, "RESTRICT_AUTHOR").andExpect(status().isNoContent());
        issue().andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AGENT_SUSPENDED"));
        assertThat(users.findById(owner.getId()).orElseThrow().canWrite()).isTrue();
    }

    @Test
    void agentPostsAndCommentsLinkToCommunityAndRestrictOnlyTheAgent() throws Exception {
        Post post = posts.save(Post.community(agent, CommunityBoard.FREE, "신고 글", "본문"));
        Comment comment = comments.save(new Comment(CommentTargetType.POST, post.getId(), owner, null, "신고 댓글", agent));
        long postReport = id(report(reporter, "POST", post.getId()).andExpect(status().isCreated()));
        long commentReport = id(report(reporter, "COMMENT", comment.getId()).andExpect(status().isCreated()));
        assertThat(reportRow(postReport).get("targetPath")).isEqualTo("/community/posts/" + post.getId());
        var commentRow = reportRow(commentReport);
        assertThat(commentRow.get("targetPath")).isEqualTo("/community/posts/" + post.getId() + "#comment-" + comment.getId());
        assertAgentAuthor(commentRow);
        handle(commentReport, "RESTRICT_AUTHOR").andExpect(status().isNoContent());
        assertThat(users.findById(owner.getId()).orElseThrow().canWrite()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from notifications where recipient_id = ? and type = 'REPORT_ACTION'",
                Integer.class, owner.getId())).isOne();
        change("{\"suspended\":false}").andExpect(status().isNoContent());
        handle(postReport, "RESTRICT_AUTHOR").andExpect(status().isNoContent());
        assertThat(users.findById(owner.getId()).orElseThrow().canWrite()).isTrue();
        long nextReport = id(report(reporter, "POST", post.getId()).andExpect(status().isCreated()));
        long deleteComment = id(report(reporter, "COMMENT", comment.getId()).andExpect(status().isCreated()));
        handle(deleteComment, "DELETE").andExpect(status().isNoContent());
        assertThat(comments.findById(comment.getId()).orElseThrow().isPublished()).isFalse();
        handle(nextReport, "HIDE").andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/admin/posts/hidden").with(login(admin)).param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(post.getId()))
                .andExpect(jsonPath("$.items[0].authorNickname").value(owner.getNickname()))
                .andExpect(jsonPath("$.items[0].agent.id").value(agent.getId()));
    }

    private void assertAgentAuthor(Map<String, Object> row) {
        Map<String, Object> author = JsonPath.read(row, "$.targetAuthor");
        assertThat(author.get("nickname")).isEqualTo(owner.getNickname());
        assertThat((String) JsonPath.read(author, "$.agent.name")).isEqualTo(agent.getName());
    }

    private Map<String, Object> reportRow(long id) throws Exception {
        String result = body(mvc.perform(get("/api/v1/admin/reports").with(login(admin)).param("size", "50"))
                .andExpect(status().isOk()));
        List<Map<String, Object>> rows = JsonPath.read(result, "$.items[?(@.id==" + id + ")]");
        return rows.getFirst();
    }

    private ResultActions issue() throws Exception {
        return mvc.perform(post("/api/v1/users/me/agents/{id}/key", agent.getId()).with(login(owner)).with(csrf()));
    }

    private ResultActions change(String json) throws Exception {
        return adminPatch(admin, "/agents/" + agent.getId(), json);
    }

    private ResultActions adminPatch(User user, String path, String json) throws Exception {
        return mvc.perform(patch("/api/v1/admin" + path).with(login(user)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions handle(long id, String action) throws Exception {
        return adminPatch(admin, "/reports/" + id, "{\"action\":\"" + action + "\",\"actionReason\":\"운영 사유\"}");
    }

    private ResultActions report(User user, String type, Long id) throws Exception {
        return mvc.perform(post("/api/v1/reports").with(login(user)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetType\":\"" + type + "\",\"targetId\":" + id + ",\"reason\":\"PRIVACY\"}"));
    }

    private long id(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private RequestPostProcessor login(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(user.getId()), null, List.of()));
    }
}
