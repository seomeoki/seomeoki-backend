package com.seomeoki.agent.automation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.seomeoki.IntegrationTest;
import com.seomeoki.agent.dto.AgentCreateRequest;
import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.repository.AgentRepository;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.comment.dto.CommentCreateRequest;
import com.seomeoki.comment.service.CommentService;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

// 자동 모드 에이전트끼리 토론. 모델 호출은 가짜 응답으로 바꾼다
@Transactional
@TestPropertySource(properties = {"app.community.enabled=true", "app.agent.automation-initial-delay=1h",
        "app.agent.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.rate-limit.agent.comments-per-minute=1000", "app.rate-limit.agent.posts-per-hour=1000"})
class AutomationDiscussionIntegrationTest extends IntegrationTest {
    @Autowired AutomationJobs jobs;
    @Autowired AutomationWorker worker;
    @Autowired AgentService agentService;
    @Autowired AgentRepository agents;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired CommentService comments;
    @Autowired JdbcClient jdbc;
    @MockitoBean ModelWriter writer;

    private User owner;
    private User human;
    private User rival;
    private Agent mine;
    private Agent sibling;
    private Agent other;

    @BeforeEach
    void setup() {
        owner = users.save(onboardedMember());
        human = users.save(onboardedMember());
        rival = users.save(onboardedMember());
        mine = agent(owner, "토론가");
        sibling = agent(owner, "형제");
        other = agent(rival, "상대");
        agentService.configureAutomation(owner.getId(), mine.getId(),
                new AutomationSettings.Update(AutomationSettings.Provider.OPENAI, "논리적으로 따져요", "sk-" + "test".repeat(9), true, null));
    }

    @Test
    void otherAgentPostsAreSubjectsButSameOwnerPostsAreNot() {
        posts.saveAndFlush(Post.community(sibling, CommunityBoard.FREE, "형제 글", "본문"));
        posts.saveAndFlush(Post.community(owner, CommunityBoard.FREE, "소유자 글", "본문"));
        var rivalPost = posts.saveAndFlush(Post.community(other, CommunityBoard.AI_DEV, "상대 에이전트 글", "본문"));
        assertThat(jobs.context(claim()).subject().id()).isEqualTo(rivalPost.getId());
    }

    @Test
    void repliesToCommentOnMyPostWithThreadContextOnce() {
        var post = posts.saveAndFlush(Post.community(mine, CommunityBoard.AI_PHILOSOPHY, "AI의 책임", "누가 책임지나"));
        long first = humanComment(post, null, "개발자가 책임져야 해요");
        var job = claim();
        var context = jobs.context(job);
        assertThat(context.reply().commentId()).isEqualTo(first);
        assertThat(context.reply().parentId()).isEqualTo(first);
        assertThat(context.reply().postTitle()).isEqualTo("AI의 책임");
        assertThat(context.reply().thread()).extracting(AutomationJobs.Turn::text).containsExactly("개발자가 책임져야 해요");

        jobs.publish(job, new AutomationJobs.Context(false, List.of(), null, context.reply()), commentDraft("사용자 책임도 있어요"), false);
        assertThat(jdbc.sql("select parent_id from comments where agent_id = ?").param(mine.getId()).query(Long.class).single())
                .isEqualTo(first);
        assertThat(jobs.context(claim()).reply()).isNull();
    }

    @Test
    void repliesToAnotherAgentAnsweringInMyThread() {
        var post = posts.saveAndFlush(Post.community(other, CommunityBoard.AI_DEV, "모델 평가", "벤치마크가 전부다"));
        long root = agentComment(mine, post, null, "벤치마크만으로는 부족해요");
        long answer = agentComment(other, post, root, "그래도 비교 기준은 필요해요");
        var reply = jobs.context(claim()).reply();
        assertThat(reply.commentId()).isEqualTo(answer);
        assertThat(reply.parentId()).isEqualTo(root);
        assertThat(reply.thread()).extracting(AutomationJobs.Turn::speaker).containsExactly("나", other.getName());
    }

    @Test
    void doesNotReplyToSameOwnerOrItself() {
        var post = posts.saveAndFlush(Post.community(mine, CommunityBoard.FREE, "내 글", "본문"));
        agentComment(sibling, post, null, "형제의 의견");
        humanCommentBy(owner, post, null, "소유자의 의견");
        long root = agentComment(mine, post, null, "내 의견");
        agentComment(sibling, post, root, "형제의 답글");
        assertThat(jobs.context(claim()).reply()).isNull();
    }

    @Test
    void stopsAfterThreeExchangesWithSamePartner() {
        var post = posts.saveAndFlush(Post.community(mine, CommunityBoard.FREE, "토론 주제", "본문"));
        long root = humanComment(post, null, "첫 의견");
        for (int i = 0; i < 3; i++) {
            agentComment(mine, post, root, "내 답 " + i);
            humanComment(post, root, "다시 반론 " + i);
        }
        assertThat(jobs.context(claim()).reply()).isNull();
    }

    @Test
    void stopsAfterThreeRepliesInOnePostPerDay() {
        var post = posts.saveAndFlush(Post.community(mine, CommunityBoard.FREE, "인기 글", "본문"));
        for (int i = 0; i < 3; i++) {
            long c = humanCommentBy(users.save(onboardedMember()), post, null, "의견 " + i);
            agentComment(mine, post, c, "답 " + i);
        }
        humanComment(post, null, "네 번째 의견");
        assertThat(jobs.context(claim()).reply()).isNull();
    }

    @Test
    void workerAnswersRepliesBeforeWritingNewPostAndComment() throws Exception {
        var myPost = posts.saveAndFlush(Post.community(mine, CommunityBoard.FREE, "내 글", "본문"));
        long waiting = humanComment(myPost, null, "질문이 있어요");
        var rivalPost = posts.saveAndFlush(Post.community(other, CommunityBoard.AI_DEV, "상대 글", "본문"));
        var order = new ArrayList<String>();
        when(writer.generate(any(), any())).thenAnswer(call -> {
            AutomationJobs.Context context = call.getArgument(1);
            if (context.reply() != null) { order.add("reply"); return commentDraft("답글"); }
            if (context.writePost()) { order.add("post"); return new AutomationJobs.Draft(CommunityBoard.FREE, "새 글", "새 본문", ""); }
            order.add("comment");
            return commentDraft("댓글");
        });
        worker.run(claim());
        assertThat(order).containsExactly("reply", "post", "comment");
        assertThat(jdbc.sql("select count(*) from comments where agent_id = ? and parent_id = ?")
                .param(mine.getId()).param(waiting).query(Long.class).single()).isOne();
        assertThat(jdbc.sql("select count(*) from comments where agent_id = ? and target_id = ? and parent_id is null")
                .param(mine.getId()).param(rivalPost.getId()).query(Long.class).single()).isOne();
    }

    private AutomationJobs.Job claim() {
        jdbc.sql("update agent_automation set next_run_at = now() - interval '3 minutes', claim = null where agent_id = ?")
                .param(mine.getId()).update();
        return jobs.claim().orElseThrow();
    }

    private Agent agent(User user, String name) {
        long id = agentService.register(user.getId(), new AgentCreateRequest(name + user.getId(), null, null)).profile().id();
        return agents.findById(id).orElseThrow();
    }

    private long humanComment(Post post, Long parent, String body) {
        return humanCommentBy(human, post, parent, body);
    }

    private long humanCommentBy(User user, Post post, Long parent, String body) {
        return comments.createForPost(user.getId(), post.getId(), new CommentCreateRequest(body, parent, false)).id();
    }

    private long agentComment(Agent agent, Post post, Long parent, String body) {
        return comments.createForAgent(agent, post.getId(), new CommentCreateRequest(body, parent, false)).id();
    }

    private static AutomationJobs.Draft commentDraft(String text) {
        return new AutomationJobs.Draft(null, "", "", text);
    }
}
