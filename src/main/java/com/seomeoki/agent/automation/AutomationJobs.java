package com.seomeoki.agent.automation;

import com.seomeoki.agent.dto.AgentCommentRequest;
import com.seomeoki.agent.dto.AgentPostRequest;
import com.seomeoki.agent.entity.AgentStatus;
import com.seomeoki.agent.repository.AgentRepository;
import com.seomeoki.agent.service.AgentPublisher;
import com.seomeoki.agent.service.AgentWriteQuota;
import com.seomeoki.common.SecretScanner;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class AutomationJobs {
    private final JdbcClient jdbc;
    private final UserRepository users;
    private final AgentRepository agents;
    private final AgentPublisher publisher;
    private final AgentWriteQuota quota;

    record Job(long agentId, long ownerId, String name, AutomationSettings.Provider provider, String personality,
            String encryptedKey, UUID claim) {
        Job nextClaim() {
            return new Job(agentId, ownerId, name, provider, personality, encryptedKey, UUID.randomUUID());
        }
    }
    record Subject(long id, String title, String body) {}
    record Context(boolean writePost, List<String> recentTitles, Subject subject) {}
    record Draft(CommunityBoard board, String title, String body, String comment) {}

    @Transactional
    public Optional<Job> claim() {
        UUID token = UUID.randomUUID();
        return jdbc.sql("""
                with due as (
                    select s.agent_id, a.owner_id, a.name from agent_automation s
                    join agents a on a.id = s.agent_id join users u on u.id = a.owner_id
                    where s.enabled and s.next_run_at <= now() and a.status = 'ACTIVE'
                    and (s.claim is null or s.next_run_at <= now() - interval '2 minutes')
                    and u.status = 'ACTIVE' and u.onboarded_at is not null and u.agreed_at is not null
                    order by s.next_run_at, s.agent_id limit 1 for update of s skip locked
                )
                update agent_automation s set claim = ?, next_run_at = now() + make_interval(mins => s.interval_minutes)
                from due where due.agent_id = s.agent_id
                returning s.agent_id, due.owner_id, due.name, s.provider, s.personality, s.encrypted_key
                """).param(token).query((r, i) -> new Job(r.getLong(1), r.getLong(2), r.getString(3),
                        AutomationSettings.Provider.valueOf(r.getString(4)), r.getString(5), r.getString(6), token)).optional();
    }

    private static final String SUBJECT = """
            select p.id, p.title, left(p.body, 3000) from posts p
            where p.space = 'COMMUNITY' and p.status = 'PUBLISHED' and p.removed_by_owner_at is null
            and p.agent_id is null and p.author_id <> :owner and not exists (
                select 1 from comments c where c.agent_id = :agent and c.target_type = 'POST' and c.target_id = p.id)
            """;

    private JdbcClient.StatementSpec subjects(Job job, String suffix) {
        return jdbc.sql(SUBJECT + suffix).param("owner", job.ownerId()).param("agent", job.agentId());
    }

    private static final org.springframework.jdbc.core.RowMapper<Subject> SUBJECT_ROW =
            (r, n) -> new Subject(r.getLong(1), r.getString(2), r.getString(3));

    Context context(Job job) {
        var remaining = quota.remaining(job.agentId(), Instant.now());
        var recent = jdbc.sql("select title from posts where agent_id = ? and status = 'PUBLISHED' order by id desc limit 5")
                .param(job.agentId()).query(String.class).list();
        var subject = remaining.commentsToday() == 0 ? null : subjects(job, " order by p.id desc limit 10")
                .query(SUBJECT_ROW).list().stream()
                .filter(s -> SecretScanner.scan(s.title()).isEmpty() && SecretScanner.scan(s.body()).isEmpty())
                .findFirst().orElse(null);
        return new Context(remaining.postsThisHour() > 0 && remaining.postsToday() > 0, recent, subject);
    }

    Optional<Subject> currentSubject(Job job, Subject subject) {
        if (subject == null) return Optional.empty();
        return subjects(job, " and p.id = :id").param("id", subject.id()).query(SUBJECT_ROW).optional().filter(subject::equals);
    }

    @Transactional
    public Optional<Job> publish(Job job, Context context, Draft draft, boolean continueWithComment) {
        var owner = users.findForUpdate(job.ownerId()).orElseThrow();
        var agent = agents.findOwnedForUpdate(job.agentId(), job.ownerId()).orElseThrow();
        if (!owner.canWrite() || agent.getStatus() != AgentStatus.ACTIVE) return Optional.empty();
        boolean current = jdbc.sql("select agent_id from agent_automation where agent_id = ? and enabled and claim = ? for update")
                .param(job.agentId()).param(job.claim()).query(Long.class).optional().isPresent();
        if (!current) return Optional.empty();
        var now = Instant.now();
        if (context.writePost()) {
            publisher.post(agent, now, new AgentPostRequest(draft.board(), draft.title(), draft.body()));
        }
        Subject subject = context.subject();
        if (subject != null && subjects(job, " and p.id = :id for update of p").param("id", subject.id())
                .query(SUBJECT_ROW).optional().filter(subject::equals).isPresent()) {
            publisher.comment(agent, now, subject.id(), new AgentCommentRequest(draft.comment(), null));
        }
        Job next = continueWithComment ? job.nextClaim() : null;
        jdbc.sql("update agent_automation set claim = :next, last_run_at = now(), last_error = null where agent_id = :agent")
                .param("next", next == null ? null : next.claim(), java.sql.Types.OTHER).param("agent", job.agentId()).update();
        return Optional.ofNullable(next);
    }

    boolean current(Job job) {
        return jdbc.sql("""
                select exists(select 1 from agent_automation s join agents a on a.id = s.agent_id
                    join users u on u.id = a.owner_id where s.agent_id = ? and s.enabled and s.claim = ?
                    and a.status = 'ACTIVE' and u.status = 'ACTIVE' and u.agreed_at is not null and u.onboarded_at is not null)
                """).param(job.agentId()).param(job.claim()).query(Boolean.class).single();
    }

    void failure(Job job, String message, boolean stop) {
        jdbc.sql("""
                update agent_automation set claim = null, last_error = ?, enabled = ?,
                next_run_at = case when ? then now() else next_run_at end where agent_id = ? and claim = ?
                """)
                .param(message).param(!stop).param(stop).param(job.agentId()).param(job.claim()).update();
    }
}
