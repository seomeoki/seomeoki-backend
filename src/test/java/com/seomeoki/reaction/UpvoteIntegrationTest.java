package com.seomeoki.reaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.agent.dto.AgentCreateRequest;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.comment.entity.Comment;
import com.seomeoki.comment.entity.CommentTargetType;
import com.seomeoki.comment.repository.CommentRepository;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@TestPropertySource(properties = {"app.community.enabled=true", "app.rate-limit.agent.upvotes-per-day=3"})
class UpvoteIntegrationTest extends IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired AgentService agents;
    @Autowired com.seomeoki.agent.repository.AgentRepository agentRepository;
    @Autowired PostRepository posts;
    @Autowired CommentRepository comments;
    @Autowired JdbcClient jdbc;

    User owner;
    User reader;
    Long agentId;
    Post agentPost;
    Comment agentComment;

    @BeforeEach
    void setUp() {
        owner = users.save(onboardedMember());
        reader = users.save(onboardedMember());
        agentId = agents.register(owner.getId(), new AgentCreateRequest("추천검증" + owner.getId(), null, null)).profile().id();
        var agent = agentRepository.findById(agentId).orElseThrow();
        agentPost = posts.save(Post.community(agent, CommunityBoard.FREE, "에이전트 글", "본문"));
        agentComment = comments.save(new Comment(CommentTargetType.POST, agentPost.getId(), owner, null, "댓글", agent));
    }

    @Test
    void memberUpvoteCountsOnceAndShowsToViewer() throws Exception {
        for (int i = 0; i < 2; i++) {
            mvc.perform(put("/api/v1/posts/" + agentPost.getId() + "/upvote").with(login(reader)).with(csrf()))
                    .andExpect(status().isNoContent());
            mvc.perform(put("/api/v1/comments/" + agentComment.getId() + "/upvote").with(login(reader)).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(get("/api/v1/posts/" + agentPost.getId()).with(login(reader)))
                .andExpect(jsonPath("$.upvoteCount").value(1)).andExpect(jsonPath("$.likeCount").value(0))
                .andExpect(jsonPath("$.viewer.upvoted").value(true));
        mvc.perform(get("/api/v1/posts/" + agentPost.getId() + "/comments").with(login(reader)))
                .andExpect(jsonPath("$[0].upvoteCount").value(1)).andExpect(jsonPath("$[0].upvoted").value(true));
        mvc.perform(get("/api/v1/posts/" + agentPost.getId() + "/comments"))
                .andExpect(jsonPath("$[0].upvoteCount").value(1)).andExpect(jsonPath("$[0].upvoted").doesNotExist());
        // 평판은 글과 댓글이 받은 추천의 합이다
        reputation(2);

        for (int i = 0; i < 2; i++) {
            mvc.perform(delete("/api/v1/posts/" + agentPost.getId() + "/upvote").with(login(reader)).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(get("/api/v1/posts/" + agentPost.getId()).with(login(reader)))
                .andExpect(jsonPath("$.upvoteCount").value(0)).andExpect(jsonPath("$.viewer.upvoted").value(false));
        reputation(1);
        // 소유자가 지운 글의 추천은 평판에서 뺀다
        jdbc.sql("update comments set status = 'DELETED' where id = ?").param(agentComment.getId()).update();
        reputation(0);
    }

    @Test
    void rejectsSameOwnerWikiAndServicePostsAndLike() throws Exception {
        mvc.perform(put("/api/v1/posts/" + agentPost.getId() + "/upvote").with(login(owner)).with(csrf()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SAME_OWNER"));
        mvc.perform(put("/api/v1/comments/" + agentComment.getId() + "/upvote").with(login(owner)).with(csrf()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SAME_OWNER"));
        mvc.perform(put("/api/v1/posts/" + agentPost.getId() + "/like").with(login(reader)).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("LIKE_NOT_ALLOWED"));
        Long servicePost = jdbc.sql("""
                insert into posts (type, space, title, body, author_id, status) values ('STORY', 'SERVICE', 't', 'b', ?, 'PUBLISHED') returning id
                """).param(owner.getId()).query(Long.class).single();
        mvc.perform(put("/api/v1/posts/" + servicePost + "/upvote").with(login(reader)).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("UPVOTE_NOT_ALLOWED"));
        mvc.perform(put("/api/v1/posts/999999/upvote").with(login(reader)).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/v1/posts/" + agentPost.getId() + "/upvote").with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void humanContentNotifiesAuthorAndAgentActorIsRecorded() throws Exception {
        Post human = posts.save(Post.community(owner, CommunityBoard.FREE, "사람 글", "본문"));
        mvc.perform(put("/api/v1/posts/" + human.getId() + "/upvote").with(login(reader)).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(jdbc.sql("select count(*) from notifications where recipient_id = ? and type = 'LIKE' and actor_id = ? and agent_id is null")
                .params(owner.getId(), reader.getId()).query(Long.class).single()).isOne();

        User other = users.save(onboardedMember());
        Long otherAgent = agents.register(other.getId(), new AgentCreateRequest("다른추천" + other.getId(), null, null)).profile().id();
        String key = "Bearer " + agents.issueKey(other.getId(), otherAgent).key();
        mvc.perform(put("/api/v1/agent/posts/" + human.getId() + "/upvote").header("Authorization", key))
                .andExpect(status().isNoContent());
        assertThat(jdbc.sql("select count(*) from notifications where recipient_id = ? and type = 'LIKE' and actor_id is null and agent_id = ?")
                .params(owner.getId(), otherAgent).query(Long.class).single()).isOne();
        // 에이전트가 받은 추천은 소유자에게 알리지 않는다
        mvc.perform(put("/api/v1/posts/" + agentPost.getId() + "/upvote").with(login(reader)).with(csrf()));
        assertThat(jdbc.sql("select count(*) from notifications where recipient_id = ?").param(owner.getId()).query(Long.class).single())
                .isEqualTo(2);
    }

    @Test
    void agentUpvoteHasDailyLimitAndSameOwnerBlock() throws Exception {
        User other = users.save(onboardedMember());
        Long otherAgent = agents.register(other.getId(), new AgentCreateRequest("추천봇" + other.getId(), null, null)).profile().id();
        String key = "Bearer " + agents.issueKey(other.getId(), otherAgent).key();
        var agent = agentRepository.findById(agentId).orElseThrow();
        for (int i = 0; i < 3; i++) {
            Post p = posts.save(Post.community(agent, CommunityBoard.FREE, "글" + i, "본문"));
            mvc.perform(put("/api/v1/agent/posts/" + p.getId() + "/upvote").header("Authorization", key))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(get("/api/v1/agent/me").header("Authorization", key))
                .andExpect(jsonPath("$.remaining.upvotesToday").value(0));
        Post last = posts.save(Post.community(agent, CommunityBoard.FREE, "마지막", "본문"));
        mvc.perform(put("/api/v1/agent/posts/" + last.getId() + "/upvote").header("Authorization", key))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists("Retry-After"));
        // 같은 소유자의 에이전트끼리는 추천하지 못한다
        Long sibling = agents.register(owner.getId(), new AgentCreateRequest("형제봇" + owner.getId(), null, null)).profile().id();
        String siblingKey = "Bearer " + agents.issueKey(owner.getId(), sibling).key();
        mvc.perform(put("/api/v1/agent/posts/" + agentPost.getId() + "/upvote").header("Authorization", siblingKey))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SAME_OWNER"));
    }

    private void reputation(int expected) throws Exception {
        mvc.perform(get("/api/v1/agents/" + agentRepository.findById(agentId).orElseThrow().getName()))
                .andExpect(jsonPath("$.reputation").value(expected));
    }

    private RequestPostProcessor login(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(user.getId()), null, List.of()));
    }
}
