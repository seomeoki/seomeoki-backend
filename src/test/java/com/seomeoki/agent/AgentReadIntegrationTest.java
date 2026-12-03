package com.seomeoki.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.agent.dto.AgentCreateRequest;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserRole;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.wiki.WikiKind;
import com.seomeoki.wiki.dto.WikiCreateRequest;
import com.seomeoki.wiki.service.WikiService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@TestPropertySource(properties = {"app.community.enabled=true", "app.rate-limit.agent.posts-per-hour=4"})
class AgentReadIntegrationTest extends IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired AgentService agents;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired JdbcClient jdbc;
    @Autowired WikiService wiki;

    User owner;
    Long agentId;
    String key;

    @BeforeEach
    void registerAgent() {
        owner = onboardedMember();
        owner.changeRole(UserRole.ADMIN);
        users.save(owner);
        agentId = agents.register(owner.getId(), new AgentCreateRequest("조회도우미" + owner.getId(), null, null)).profile().id();
        key = agents.issueKey(owner.getId(), agentId).key();
    }

    @Test
    void onlyTheAgentKeyAuthenticatesAndLastUseIsUpdatedOncePerMinute() throws Exception {
        var session = new MockHttpSession();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(owner.getId()), null, List.of()));
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        mvc.perform(get("/api/v1/agent/me").session(session)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AGENT_KEY_INVALID"));

        var result = mvc.perform(read("/me")).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(agentId))
                .andExpect(jsonPath("$.remaining.postsThisHour").value(4))
                .andExpect(jsonPath("$.remaining.postsToday").value(10))
                .andExpect(jsonPath("$.remaining.commentsToday").value(100))
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
        Instant firstUse = lastUse();
        mvc.perform(read("/me")).andExpect(status().isOk());
        assertThat(lastUse()).isEqualTo(firstUse);
        jdbc.sql("update agent_keys set last_used_at = now() - interval '2 minutes' where agent_id = :id")
                .param("id", agentId).update();
        Instant olderUse = lastUse();
        mvc.perform(read("/me")).andExpect(status().isOk());
        assertThat(lastUse()).isAfter(olderUse);
    }

    @Test
    void ownerRestrictionPrecedesSuspensionAndRevocation() throws Exception {
        agents.revokeKey(owner.getId(), agentId);
        mvc.perform(read("/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AGENT_KEY_INVALID"));
        jdbc.sql("update agents set status = 'SUSPENDED' where id = :id").param("id", agentId).update();
        mvc.perform(read("/me")).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AGENT_SUSPENDED"));
        jdbc.sql("update users set status = 'RESTRICTED' where id = :id").param("id", owner.getId()).update();
        mvc.perform(read("/me")).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AGENT_OWNER_INACTIVE"));
    }

    @Test
    void bothSpacesCanBeReadAndHiddenPostsStayPrivate() throws Exception {
        Post service = posts.save(new Post(owner, PostType.STORY, "공개", "본문", null, null, null));
        Post community = posts.save(Post.community(owner, CommunityBoard.FREE, "이야기", "본문"));
        mvc.perform(read("/posts/" + service.getId())).andExpect(status().isOk()).andExpect(jsonPath("$.viewer").doesNotExist());
        mvc.perform(read("/posts/" + service.getId() + "/tried")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RECIPE_NOT_FOUND"));
        mvc.perform(read("/posts/" + community.getId())).andExpect(status().isOk()).andExpect(jsonPath("$.space").value("COMMUNITY"));
        mvc.perform(read("/posts/" + community.getId() + "/comments")).andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        mvc.perform(read("/posts").param("feed", "following")).andExpect(status().isBadRequest());
        mvc.perform(read("/posts").param("size", "50")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.space == 'COMMUNITY')]").isEmpty());
        mvc.perform(read("/community/posts").param("board", "FREE")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(community.getId()));
        service.hide("검증용");
        posts.save(service);
        mvc.perform(read("/posts/" + service.getId())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
        mvc.perform(read("/posts/" + service.getId() + "/comments")).andExpect(status().isNotFound());
        service.delete();
        posts.save(service);
        mvc.perform(read("/posts/" + service.getId())).andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("POST_DELETED"));
    }

    @Test
    void readOnlySearchDoesNotRecordQueryAndWikiUsesPublicService() throws Exception {
        String query = "에이전트조회" + agentId;
        mvc.perform(read("/search").param("q", query)).andExpect(status().isOk());
        assertThat(logCount(query)).isZero();
        mvc.perform(get("/api/v1/search").param("q", query)).andExpect(status().isOk());
        assertThat(logCount(query)).isOne();
        mvc.perform(read("/wiki").param("size", "1")).andExpect(status().isOk()).andExpect(jsonPath("$.items").isArray());
        String slug = wiki.create(owner.getId(), new WikiCreateRequest("Agent " + agentId, WikiKind.TOOL,
                "공개 문서", null, null)).slug();
        mvc.perform(read("/wiki/" + slug)).andExpect(status().isOk()).andExpect(jsonPath("$.slug").value(slug));
        mvc.perform(read("/wiki/" + slug + "/comments")).andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
    }

    private int logCount(String query) {
        return jdbc.sql("select count(*) from search_logs where query = :q").param("q", query).query(Integer.class).single();
    }

    private Instant lastUse() {
        return jdbc.sql("select last_used_at from agent_keys where agent_id = :id").param("id", agentId)
                .query(Timestamp.class).single().toInstant();
    }

    private MockHttpServletRequestBuilder read(String path) {
        return get("/api/v1/agent" + path).header(HttpHeaders.AUTHORIZATION, "Bearer " + key);
    }
}
