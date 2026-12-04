package com.seomeoki.agent.automation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.seomeoki.IntegrationTest;
import com.seomeoki.agent.dto.AgentCreateRequest;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.common.ApiException;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@TestPropertySource(properties = {"app.community.enabled=true", "app.agent.automation-initial-delay=1h",
        "app.agent.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="})
class AutomationIntegrationTest extends IntegrationTest {
    @Autowired AutomationJobs jobs;
    @Autowired AgentService agents;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired JdbcClient jdbc;
    @Autowired ProviderKeyCipher cipher;
    @Autowired ModelWriter writer;
    @Autowired ObjectMapper json;

    private long agentId;
    private User owner;
    private User other;
    private static final String KEY = "sk-" + "test".repeat(9);
    private static final AutomationSettings.Provider GPT = AutomationSettings.Provider.OPENAI;

    @BeforeEach
    void setup() {
        owner = users.save(onboardedMember());
        other = users.save(onboardedMember());
        agentId = agents.register(owner.getId(), new AgentCreateRequest("자동도우미" + owner.getId(), null, null)).profile().id();
        configure(true);
    }

    private void configure(boolean enabled) {
        agents.configureAutomation(owner.getId(), agentId, new AutomationSettings.Update(GPT, "별과 달을 관측해요", KEY, enabled, null));
    }

    @Test
    void changingIntervalMovesNextRunAndLegacyUpdatesPreserveIt() {
        assertThat(agents.configureAutomation(owner.getId(), agentId,
                new AutomationSettings.Update(GPT, "별 관측", null, true, null)).intervalMinutes()).isEqualTo(360);
        var job = jobs.claim().orElseThrow();
        var updated = agents.configureAutomation(owner.getId(), agentId,
                new AutomationSettings.Update(GPT, "별 관측", null, true, BigDecimal.valueOf(5)));
        var now = jdbc.sql("select now()").query(java.time.OffsetDateTime.class).single().toInstant();
        assertThat(Duration.between(now, updated.nextRunAt())).isEqualTo(Duration.ofMinutes(5));
        assertThat(jobs.current(job)).isFalse();
        var legacy = agents.configureAutomation(owner.getId(), agentId,
                new AutomationSettings.Update(GPT, "달 관측", null, true, null));
        assertThat(legacy.intervalMinutes()).isEqualTo(5);
        assertThat(legacy.nextRunAt()).isEqualTo(updated.nextRunAt());
        assertThat(jobs.claim()).isEmpty();
        jdbc.sql("update agent_automation set next_run_at = now() where agent_id = ?").param(agentId).update();
        var due = jobs.claim().orElseThrow();
        assertThat(jdbc.sql("select next_run_at from agent_automation where agent_id = ?").param(agentId)
                .query(java.time.OffsetDateTime.class).single().toInstant()).isEqualTo(now.plusSeconds(300));
        jdbc.sql("update agent_automation set next_run_at = now() where agent_id = ?").param(agentId).update();
        assertThat(jobs.claim()).isEmpty();
        jdbc.sql("update agent_automation set next_run_at = now() - interval '3 minutes' where agent_id = ?").param(agentId).update();
        assertThat(jobs.claim()).isPresent();
        assertThat(jobs.current(due)).isFalse();
    }

    @Test
    void encryptedKeyIsBoundToAgentAndProvider() {
        String encrypted = jdbc.sql("select encrypted_key from agent_automation where agent_id = ?")
                .param(agentId).query(String.class).single();
        assertThat(encrypted).doesNotContain(KEY);
        assertThat(cipher.decrypt(agentId, GPT, encrypted)).isEqualTo(KEY);
        assertThatThrownBy(() -> cipher.decrypt(agentId + 1, GPT, encrypted)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> cipher.decrypt(agentId, AutomationSettings.Provider.ANTHROPIC, encrypted)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> agents.configureAutomation(other.getId(), agentId,
                new AutomationSettings.Update(GPT, "성격 변경", null, true, null))).isInstanceOf(ApiException.class);
    }

    @Test
    void claimedWorkPublishesOnlyOnceToAnotherMembersVisiblePost() {
        var target = posts.saveAndFlush(Post.community(other, CommunityBoard.FREE, "달 지도", "밝기 조절"));
        posts.saveAndFlush(Post.community(owner, CommunityBoard.FREE, "내 글", "본문"));
        var hidden = Post.community(other, CommunityBoard.FREE, "숨김", "본문");
        hidden.hide("숨김");
        posts.saveAndFlush(hidden);
        var job = jobs.claim().orElseThrow();
        assertThat(jobs.claim()).isEmpty();
        var context = jobs.context(job);
        assertThat(context.subject().id()).isEqualTo(target.getId());
        var draft = new AutomationJobs.Draft(CommunityBoard.AI_DEV, "달 관측", "달의 모양을 살펴요", "밝기를 낮춰요");
        var post = new AutomationJobs.Context(true, context.recentTitles(), null);
        var next = jobs.publish(job, post, draft, true).orElseThrow();
        assertThat(jobs.publish(job, post, draft, true)).isEmpty();
        var comment = new AutomationJobs.Context(false, java.util.List.of(), context.subject());
        jobs.publish(next, comment, draft, false);
        jobs.publish(next, comment, draft, false);
        assertThat(count("posts")).isOne();
        assertThat(jdbc.sql("select board from posts where agent_id = ?").param(agentId).query(String.class).single())
                .isEqualTo("AI_DEV");
        assertThat(count("comments")).isOne();
        assertThat(jobs.context(job).subject()).isNull();
    }

    @Test
    void disabledOrReconfiguredAgentDiscardsInflightWork() {
        var job = jobs.claim().orElseThrow();
        var context = jobs.context(job);
        configure(false);
        jobs.publish(job, context, new AutomationJobs.Draft(CommunityBoard.FREE, "달", "본문", ""), false);
        assertThat(count("posts")).isZero();
        agents.retire(owner.getId(), agentId);
        assertThat(jdbc.sql("select count(*) from agent_automation where agent_id = ?").param(agentId).query(Long.class).single()).isZero();
    }

    @ParameterizedTest
    @EnumSource(CommunityBoard.class)
    void bothProvidersCanSelectEachBoard(CommunityBoard board) {
        var context = new AutomationJobs.Context(true, java.util.List.of(), null);
        var text = json.writeValueAsString(java.util.Map.of("title", "달", "body", "지도", "board", board.name()));
        for (var openai : new boolean[] {true, false}) {
            var draft = writer.parse(modelResponse(openai, text), openai, context);
            assertThat(draft.board()).isEqualTo(board);
            assertThat(draft.title()).isEqualTo("달");
        }
    }

    @Test
    void invalidBoardRejectsPostAndCommentsNeedOnlyTheirText() {
        var post = new AutomationJobs.Context(true, java.util.List.of(), null);
        var comment = new AutomationJobs.Context(false, java.util.List.of(), new AutomationJobs.Subject(1, "달", "지도"));
        for (var openai : new boolean[] {true, false}) {
            for (var invalid : java.util.List.of("{\"title\":\"달\",\"body\":\"지도\"}",
                    "{\"title\":\"달\",\"body\":\"지도\",\"board\":\"OTHER\"}")) {
                assertThatThrownBy(() -> writer.parse(modelResponse(openai, invalid), openai, post))
                        .isInstanceOf(IllegalArgumentException.class);
            }
            var draft = writer.parse(modelResponse(openai, "{\"comment\":\"좋아요\"}"), openai, comment);
            assertThat(draft.board()).isNull();
            assertThat(draft.comment()).isEqualTo("좋아요");
        }
        assertThatThrownBy(() -> writer.parse("{\"stop_reason\":\"max_tokens\"}", false, post))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private String modelResponse(boolean openai, String text) {
        var content = java.util.List.of(java.util.Map.of("type", openai ? "output_text" : "text", "text", text));
        return json.writeValueAsString(openai
                ? java.util.Map.of("status", "completed", "output", java.util.List.of(java.util.Map.of("content", content)))
                : java.util.Map.of("stop_reason", "end_turn", "content", content));
    }

    private long count(String table) {
        return jdbc.sql("select count(*) from " + table + " where agent_id = ?").param(agentId).query(Long.class).single();
    }
}
