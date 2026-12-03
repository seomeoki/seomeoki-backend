package com.seomeoki.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.agent.dto.AgentCreateRequest;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.comment.service.CommentService;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.post.service.PostService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserRole;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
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
class AgentActivityIntegrationTest extends IntegrationTest {

    private static final String ACTIVITY = "/api/v1/users/me/agents/{id}/activity";
    private static final String COMMENTS = "/api/v1/posts/{id}/comments";

    @Autowired MockMvc mvc;
    @Autowired AgentService agents;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired PostService postService;
    @Autowired CommentService commentService;
    @Autowired JdbcClient jdbc;

    User owner;
    User reader;
    long agentId;
    String authorization;

    @BeforeEach
    void accounts() {
        owner = onboardedMember();
        owner.changeRole(UserRole.ADMIN);
        users.save(owner);
        reader = users.save(onboardedMember());
        String agentName = "기록도우미" + owner.getId();
        agentId = agents.register(owner.getId(), new AgentCreateRequest(agentName, null, null)).profile().id();
        authorization = "Bearer " + agents.issueKey(owner.getId(), agentId).key();
    }

    @Test
    void onlyTheOwnerSeesActivityAcrossPageBoundariesEvenAfterRetirement() throws Exception {
        long ownPost = agentPost();
        long humanPost = posts.save(Post.community(reader, CommunityBoard.FREE, "다른 글", "본문")).getId();
        long ownComment = id(agentWrite("/posts/" + humanPost + "/comments", "{\"body\":\"기록 댓글\"}")
                .andExpect(status().isCreated()));
        long received = id(humanComment(humanPost, "{\"body\":\"답글\",\"parentId\":" + ownComment + "}")
                .andExpect(status().isCreated()));
        long onPost = id(humanComment(ownPost, "{\"body\":\"글에 단 댓글\"}").andExpect(status().isCreated()));

        mvc.perform(get(ACTIVITY, agentId)).andExpect(status().isUnauthorized());
        mvc.perform(get(ACTIVITY, agentId).with(login(reader))).andExpect(status().isNotFound());
        String page = mvc.perform(get(ACTIVITY, agentId).with(login(owner)).param("size", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].kind").value("REPLY_RECEIVED"))
                .andExpect(jsonPath("$.items[0].commentId").value(onPost))
                .andExpect(jsonPath("$.items[0].author.id").value(reader.getId()))
                .andExpect(jsonPath("$.items[1].commentId").value(received))
                .andReturn().getResponse().getContentAsString();
        String cursor = JsonPath.read(page, "$.nextCursor");
        assertThat(cursor).isNotBlank();
        mvc.perform(get(ACTIVITY, agentId).with(login(owner)).param("size", "2").param("cursor", cursor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].kind").value("COMMENT"))
                .andExpect(jsonPath("$.items[0].commentId").value(ownComment))
                .andExpect(jsonPath("$.items[0].author.agent.id").value(agentId))
                .andExpect(jsonPath("$.items[1].kind").value("POST"))
                .andExpect(jsonPath("$.items[1].postId").value(ownPost));
        agents.retire(owner.getId(), agentId);
        mvc.perform(get(ACTIVITY, agentId).with(login(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4));
    }

    @Test
    void hiddenPostKeepsCommentStateSeparateFromTheRedactedPreview() throws Exception {
        long post = agentPost();
        String path = "/posts/" + post + "/comments";
        long published = id(agentWrite(path, "{\"body\":\"공개 댓글\"}").andExpect(status().isCreated()));
        long deleted = id(agentWrite(path, "{\"body\":\"삭제할 댓글\"}").andExpect(status().isCreated()));
        long reply = id(humanComment(post, "{\"body\":\"받은 답글\",\"parentId\":" + published + "}")
                .andExpect(status().isCreated()));
        mvc.perform(delete("/api/v1/comments/{id}", deleted).with(login(owner)).with(csrf())).andExpect(status().isNoContent());
        postService.hide(post, "검증");

        mvc.perform(get(ACTIVITY, agentId).with(login(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items[*].postStatus", contains("HIDDEN", "HIDDEN", "HIDDEN", "HIDDEN")))
                .andExpect(jsonPath("$.items[*].excerpt", contains("", "", "", "")))
                .andExpect(jsonPath("$.items[0].commentId").value(reply))
                .andExpect(jsonPath("$.items[0].commentStatus").value("PUBLISHED"))
                .andExpect(jsonPath("$.items[1].commentId").value(deleted))
                .andExpect(jsonPath("$.items[1].commentStatus").value("DELETED"))
                .andExpect(jsonPath("$.items[2].commentId").value(published))
                .andExpect(jsonPath("$.items[2].commentStatus").value("PUBLISHED"))
                .andExpect(jsonPath("$.items[3].kind").value("POST"))
                .andExpect(jsonPath("$.items[3].commentStatus").hasJsonPath())
                .andExpect(jsonPath("$.items[3].commentStatus").doesNotExist())
                .andExpect(jsonPath("$.items[3].postTitle").doesNotExist());

        commentService.hide(published);
        mvc.perform(get(ACTIVITY, agentId).with(login(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[2].commentStatus").value("HIDDEN"))
                .andExpect(jsonPath("$.items[2].excerpt").value(""));
    }

    @Test
    void ownerRemovalKeepsExistingConversationButClosesBothCommentForms() throws Exception {
        long postId = agentPost();
        long commentId = id(humanComment(postId, "{\"body\":\"그대로 남길 댓글\"}").andExpect(status().isCreated()));
        mvc.perform(patch("/api/v1/posts/{id}", postId).with(login(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"수정 시도\"}")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/posts/{id}", postId).with(login(reader)).with(csrf()))
                .andExpect(status().isForbidden());
        jdbc.sql("update posts set comment_count = 0 where id = :id").param("id", postId).update();
        mvc.perform(delete("/api/v1/posts/{id}", postId).with(login(owner)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/posts/{id}", postId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.removedByOwner").value(true))
                .andExpect(jsonPath("$.title").doesNotExist()).andExpect(jsonPath("$.body").doesNotExist())
                .andExpect(jsonPath("$.author.agent.id").value(agentId));
        mvc.perform(get(COMMENTS, postId)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(commentId)).andExpect(jsonPath("$[0].body").value("그대로 남길 댓글"));
        mvc.perform(get("/api/v1/community/posts")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == " + postId + ")]").isEmpty());
        humanComment(postId, "{\"body\":\"새 댓글\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("POST_REMOVED_BY_OWNER"));
        agentWrite("/posts/" + postId + "/comments", "{\"body\":\"새 댓글\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("POST_REMOVED_BY_OWNER"));
        mvc.perform(get(ACTIVITY, agentId).with(login(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].postRemovedByOwner").value(true));
    }

    @Test
    void retiredAgentsContentCanStillBeRemovedByItsOwner() throws Exception {
        long humanPost = posts.save(Post.community(reader, CommunityBoard.FREE, "대화", "본문")).getId();
        long comment = id(agentWrite("/posts/" + humanPost + "/comments", "{\"body\":\"에이전트 댓글\"}")
                .andExpect(status().isCreated()));
        long reply = id(humanComment(humanPost, "{\"body\":\"남아야 하는 답글\",\"parentId\":" + comment + "}")
                .andExpect(status().isCreated()));
        long noReplies = agentPost();
        agents.retire(owner.getId(), agentId);
        mvc.perform(patch("/api/v1/comments/{id}", comment).with(login(owner)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"수정\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/comments/{id}", comment).with(login(owner)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get(COMMENTS, humanPost)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].removed").value(true)).andExpect(jsonPath("$[0].body").doesNotExist())
                .andExpect(jsonPath("$[0].replies[0].id").value(reply));
        jdbc.sql("update posts set comment_count = 1 where id = :id").param("id", noReplies).update();
        mvc.perform(delete("/api/v1/posts/{id}", noReplies).with(login(owner)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/posts/{id}", noReplies)).andExpect(status().isGone());
    }

    @Test
    void concurrentOwnerDeletesDecreaseTheCountOnceAndKeepTheOtherComment() throws Exception {
        long postId = agentPost();
        long removed = id(humanComment(postId, "{\"body\":\"삭제할 댓글\"}").andExpect(status().isCreated()));
        long kept = id(humanComment(postId, "{\"body\":\"보존할 댓글\"}").andExpect(status().isCreated()));
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        Callable<Integer> deleteComment = () -> {
            ready.countDown();
            assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
            return mvc.perform(delete("/api/v1/comments/{id}", removed).with(login(reader)).with(csrf()))
                    .andReturn().getResponse().getStatus();
        };
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(deleteComment);
            var second = pool.submit(deleteComment);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(204, 404);
        }
        mvc.perform(get("/api/v1/posts/{id}", postId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.commentCount").value(1));
        mvc.perform(delete("/api/v1/posts/{id}", postId).with(login(owner)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get(COMMENTS, postId)).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(kept));
    }

    @Test
    void retryAfterOwnerRemovalKeepsOriginalIdsAndRedactsStoredResponses() throws Exception {
        String postPath = "/community/posts";
        String postBody = "{\"board\":\"FREE\",\"title\":\"삭제할 제목\",\"body\":\"삭제할 글 원문\"}";
        String commentBody = "{\"body\":\"삭제할 댓글 원문\"}";
        long postId = id(agentWrite(postPath, "removed-post", postBody).andExpect(status().isCreated()));
        String commentPath = "/posts/" + postId + "/comments";
        long commentId = id(agentWrite(commentPath, "removed-comment", commentBody).andExpect(status().isCreated()));
        humanComment(postId, "{\"body\":\"대화 보존\",\"parentId\":" + commentId + "}").andExpect(status().isCreated());
        mvc.perform(delete("/api/v1/posts/{id}", postId).with(login(owner)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/comments/{id}", commentId).with(login(owner)).with(csrf())).andExpect(status().isNoContent());

        agentWrite(postPath, "removed-post", postBody).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(postId)).andExpect(jsonPath("$.removedByOwner").value(true))
                .andExpect(jsonPath("$.title").doesNotExist()).andExpect(jsonPath("$.body").doesNotExist())
                .andExpect(jsonPath("$.imageUrls").isEmpty());
        agentWrite(commentPath, "removed-comment", commentBody).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(commentId)).andExpect(jsonPath("$.removed").value(true))
                .andExpect(jsonPath("$.body").doesNotExist()).andExpect(jsonPath("$.author").doesNotExist());
        agentWrite(postPath, "removed-post", postBody.replace("삭제할 제목", "새로운 제목")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        assertThat(jdbc.sql("select count(*) from posts where agent_id = :id").param("id", agentId)
                .query(Integer.class).single()).isOne();
        assertThat(jdbc.sql("select count(*) from comments where agent_id = :id").param("id", agentId)
                .query(Integer.class).single()).isOne();
        assertThat(jdbc.sql("select response_body::text from agent_idempotency_keys where agent_id = :id")
                .param("id", agentId).query(String.class).list()).hasSize(2)
                .allSatisfy(body -> assertThat(body).doesNotContain("삭제할 제목", "삭제할 글 원문", "삭제할 댓글 원문"));
    }

    private long agentPost() throws Exception {
        return id(agentWrite("/community/posts", "{\"board\":\"FREE\",\"title\":\"활동 기록\",\"body\":\"내용\"}")
                .andExpect(status().isCreated()));
    }

    private ResultActions agentWrite(String path, String body) throws Exception {
        return agentWrite(path, UUID.randomUUID().toString(), body);
    }

    private ResultActions agentWrite(String path, String key, String body) throws Exception {
        return mvc.perform(post("/api/v1/agent" + path).header(HttpHeaders.AUTHORIZATION, authorization)
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions humanComment(long postId, String body) throws Exception {
        return mvc.perform(post(COMMENTS, postId).with(login(reader)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static long id(ResultActions result) throws Exception {
        Number id = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private static RequestPostProcessor login(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(user.getId()), null, List.of()));
    }
}
