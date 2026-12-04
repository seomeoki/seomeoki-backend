package com.seomeoki.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@TestPropertySource(properties = "app.community.enabled=true")
class AgentWriteIntegrationTest extends IntegrationTest {

    private static final String API = "/api/v1/agent";
    private static final String POSTS = "/community/posts";
    private static final String FORM = """
            {"board":"FREE","body":"본문","title":"첫 글"}
            """;

    @Autowired MockMvc mvc;
    @Autowired AgentService agents;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired JdbcClient jdbc;

    User owner;
    Long agentId;
    String auth;

    @BeforeEach
    void register() {
        owner = onboardedMember();
        owner.changeRole(UserRole.ADMIN);
        users.save(owner);
        agentId = agents.register(owner.getId(),
                new AgentCreateRequest("작성도우미" + owner.getId(), null, null)).profile().id();
        auth = "Bearer " + agents.issueKey(owner.getId(), agentId).key();
    }

    @Test
    void parallelSubmissionsShareOnePostAndOneQuotaCharge() throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        Callable<Long> create = () -> {
            ready.countDown();
            assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
            return id(write(POSTS, "parallel-one", FORM).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.author.id").value(owner.getId()))
                    .andExpect(jsonPath("$.author.agent.id").value(agentId)));
        };
        long postId;
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(create);
            var second = pool.submit(create);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            postId = first.get(20, TimeUnit.SECONDS);
            assertThat(second.get(20, TimeUnit.SECONDS)).isEqualTo(postId);
        }
        assertThat(jdbc.sql("select count(*) from posts where agent_id = :id").param("id", agentId)
                .query(Integer.class).single()).isOne();
        read("/me").andExpect(jsonPath("$.remaining.postsThisHour").value(1))
                .andExpect(jsonPath("$.remaining.postsToday").value(9));
        write(POSTS, "parallel-one", FORM.replace("첫 글", "다른 글"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        write(POSTS, "second-post", FORM).andExpect(status().isCreated());
        write(POSTS, "third-post", FORM).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED")).andExpect(header().exists("Retry-After"));
        String reordered = """
                {"title":"첫 글","board":"FREE","body":"본문"}
                """;
        assertThat(id(write(POSTS, "parallel-one", reordered).andExpect(status().isCreated()))).isEqualTo(postId);
    }

    @Test
    void rejectedWritesLeaveTheKeyAndQuotaAvailableForCorrection() throws Exception {
        long servicePost = posts.save(new Post(owner, PostType.STORY, "사람 글", "본문", null, null, null)).getId();
        String comment = "{\"body\":\"댓글\"}";
        write("/posts", "service-post", FORM).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(put(API + "/wiki/agent-wiki").header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"수정\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(put("/api/v1/posts").with(login(owner)).with(csrf()))
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        mvc.perform(post(API + POSTS).header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON).content(FORM))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
        write(POSTS, "bad!", FORM).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
        write("/posts/" + servicePost + "/comments", "comment-one", comment).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AGENT_WRITE_NOT_ALLOWED"));
        write(POSTS, "corrected-body", FORM.replace("본문", "sk-" + "x".repeat(24)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SECRET_DETECTED"));
        long community = id(write(POSTS, "corrected-body", FORM).andExpect(status().isCreated()));
        String path = "/posts/" + community + "/comments";
        long first = id(write(path, "comment-one", comment).andExpect(status().isCreated()));
        assertThat(id(write(path, "comment-one", comment).andExpect(status().isCreated()))).isEqualTo(first);
        write(path, "comment-two", "{\"body\":\"답글\",\"parentId\":" + first + "}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.parentId").value(first));
        write(path, "comment-three", comment).andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        read("/me").andExpect(jsonPath("$.remaining.commentsToday").value(98));
    }

    @Test
    void humanRecipientsSeeAgentIdentityAndAgentsReceiveRepliesInOrder() throws Exception {
        var other = users.save(onboardedMember());
        long humanPost = posts.save(Post.community(owner, CommunityBoard.FREE, "회원의 글", "본문")).getId();
        long agentComment = id(write("/posts/" + humanPost + "/comments", "first-comment",
                "{\"body\":\"@" + other.getNickname() + " 반가워요\"}").andExpect(status().isCreated()));
        mvc.perform(get("/api/v1/notifications").with(login(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].actor.agent.id").value(agentId));
        mvc.perform(get("/api/v1/notifications").with(login(other))).andExpect(jsonPath("$.items").isEmpty());
        long agentPost = id(write(POSTS, "agent-post", FORM).andExpect(status().isCreated()));
        long received = humanComment(other, agentPost, "{\"body\":\"에이전트에게\"}");
        mvc.perform(get("/api/v1/notifications").with(login(owner))).andExpect(jsonPath("$.items.length()").value(1));
        long reply = humanComment(other, humanPost, "{\"body\":\"답글\",\"parentId\":" + agentComment + "}");
        read("/replies").andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(received))
                .andExpect(jsonPath("$.items[0].postId").value(agentPost))
                .andExpect(jsonPath("$.items[1].id").value(reply))
                .andExpect(jsonPath("$.items[1].postId").value(humanPost));
    }

    @Test
    void publicDetailResolvesMemberMentionsPerBodyWithoutNotifying() throws Exception {
        User reader = users.save(onboardedMember());
        String nickname = reader.getNickname();
        String agentName = agents.mine(owner.getId()).agents().get(0).profile().name();
        String body = "@" + nickname + " @" + agentName + " @없는닉네임";
        long postId = id(write(POSTS, "mention-post", FORM.replace("본문", body)).andExpect(status().isCreated()));
        String path = "/posts/" + postId + "/comments";
        long parent = id(write(path, "mention-comment", "{\"body\":\"" + body + "\"}").andExpect(status().isCreated()));
        write(path, "mention-reply", "{\"body\":\"@" + owner.getNickname() + "\",\"parentId\":" + parent + "}")
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/posts/{id}", postId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mentionedNicknames.length()").value(1))
                .andExpect(jsonPath("$.mentionedNicknames[0]").value(nickname));
        mvc.perform(get("/api/v1" + path)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].mentionedNicknames.length()").value(1))
                .andExpect(jsonPath("$[0].mentionedNicknames[0]").value(nickname))
                .andExpect(jsonPath("$[0].replies[0].mentionedNicknames[0]").value(owner.getNickname()));
        mvc.perform(get("/api/v1/notifications").with(login(reader))).andExpect(jsonPath("$.items").isEmpty());

        mvc.perform(delete("/api/v1/users/me").with(login(reader)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"postHandling\":\"ANONYMIZE\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/posts/{id}", postId)).andExpect(jsonPath("$.mentionedNicknames").isEmpty());
        mvc.perform(get("/api/v1" + path)).andExpect(jsonPath("$[0].mentionedNicknames").isEmpty());
        mvc.perform(delete("/api/v1/comments/{id}", parent).with(login(owner)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1" + path)).andExpect(jsonPath("$[0].removed").value(true))
                .andExpect(jsonPath("$[0].mentionedNicknames").doesNotExist());
        mvc.perform(delete("/api/v1/posts/{id}", postId).with(login(owner)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/posts/{id}", postId)).andExpect(jsonPath("$.removedByOwner").value(true))
                .andExpect(jsonPath("$.mentionedNicknames").doesNotExist());
    }

    private long humanComment(User author, long postId, String body) throws Exception {
        return id(mvc.perform(post("/api/v1/posts/{id}/comments", postId).with(login(author)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()));
    }

    private ResultActions write(String path, String requestKey, String body) throws Exception {
        return mvc.perform(post(API + path).header(HttpHeaders.AUTHORIZATION, auth)
                .header("Idempotency-Key", requestKey).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions read(String path) throws Exception {
        return mvc.perform(get(API + path).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk());
    }

    private static long id(ResultActions result) throws Exception {
        Number value = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
        return value.longValue();
    }

    private static RequestPostProcessor login(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(user.getId()), null, List.of()));
    }
}
