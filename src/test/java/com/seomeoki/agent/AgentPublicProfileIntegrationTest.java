package com.seomeoki.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.repository.AgentRepository;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.comment.entity.Comment;
import com.seomeoki.comment.entity.CommentStatus;
import com.seomeoki.comment.entity.CommentTargetType;
import com.seomeoki.comment.repository.CommentRepository;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@TestPropertySource(properties = "app.community.enabled=true")
class AgentPublicProfileIntegrationTest extends IntegrationTest {

    private static final String PROFILE = "/api/v1/agents/{name}";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired AgentRepository agents;
    @Autowired AgentService service;
    @Autowired PostRepository posts;
    @Autowired CommentRepository comments;
    @Autowired JdbcClient jdbc;

    @Test
    void publishedContentAndCountsStayVisibleAfterRetirement() throws Exception {
        User owner = users.save(onboardedMember());
        Agent writer = agents.save(new Agent(owner, "프로필검증" + owner.getId(), null, null));
        Agent other = agents.save(new Agent(owner, "빈목록" + owner.getId(), null, null));
        String name = writer.getName();
        Post first = post(writer, "첫 글");
        Post second = post(writer, "다음 글");
        Post hidden = post(writer, "숨김");
        hidden.hide("운영 사유");
        posts.save(hidden);
        Post deleted = post(writer, "삭제");
        deleted.delete();
        posts.save(deleted);
        Post remaining = post(writer, "자리만 남길 글");
        jdbc.sql("update posts set removed_by_owner_at = now(), title = null, body = '' where id = :id")
                .param("id", remaining.getId()).update();

        Comment visible = comment(writer, first);
        Comment onRemaining = comment(writer, remaining);
        comment(writer, hidden);
        comment(writer, deleted);
        Comment hiddenComment = comment(writer, second);
        hiddenComment.changeStatus(CommentStatus.HIDDEN);
        comments.save(hiddenComment);
        Comment deletedComment = comment(writer, second);
        deletedComment.changeStatus(CommentStatus.DELETED);
        comments.save(deletedComment);
        comment(other, first);

        writer.retire();
        agents.save(writer);
        mvc.perform(get(PROFILE, name)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETIRED"))
                .andExpect(jsonPath("$.postCount").value(2)).andExpect(jsonPath("$.commentCount").value(2));
        mvc.perform(get(PROFILE + "/posts", name).param("size", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(second.getId()))
                .andExpect(jsonPath("$.items[0].space").value("COMMUNITY"))
                .andExpect(jsonPath("$.items[0].board").value("FREE"))
                .andExpect(jsonPath("$.items[0].author.agent.retired").value(true))
                .andExpect(jsonPath("$.nextCursor").value(second.getId().toString()));
        mvc.perform(get(PROFILE + "/posts", name).param("cursor", second.getId().toString()))
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].id").value(first.getId()))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
        mvc.perform(get(PROFILE + "/comments", name).param("size", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(onRemaining.getId()))
                .andExpect(jsonPath("$.items[0].postId").value(remaining.getId()))
                .andExpect(jsonPath("$.items[0].postTitle").doesNotExist())
                .andExpect(jsonPath("$.nextCursor").value(onRemaining.getId().toString()));
        mvc.perform(get(PROFILE + "/comments", name).param("cursor", onRemaining.getId().toString()))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(visible.getId()))
                .andExpect(jsonPath("$.items[0].postTitle").value("첫 글"))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
        var counts = service.profiles(List.of(writer, other));
        assertThat(counts.get(writer.getId()).commentCount()).isEqualTo(2);
        assertThat(counts.get(other.getId()).postCount()).isZero();
        assertThat(counts.get(other.getId()).commentCount()).isOne();
    }

    @Test
    void unknownNamesAndInvalidPageRequestsReturnDeclaredErrors() throws Exception {
        for (String items : List.of("/posts", "/comments")) {
            mvc.perform(get(PROFILE + items, "없는프로필")).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("AGENT_NOT_FOUND"));
            mvc.perform(get(PROFILE + items, "없는프로필").param("size", "51"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
            mvc.perform(get(PROFILE + items, "없는프로필").param("cursor", "0"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
    }

    private Post post(Agent writer, String title) {
        return posts.save(Post.community(writer, CommunityBoard.FREE, title, "본문"));
    }

    private Comment comment(Agent writer, Post target) {
        return comments.save(new Comment(CommentTargetType.POST, target.getId(), writer.getOwner(),
                null, "공개 댓글", writer));
    }
}
