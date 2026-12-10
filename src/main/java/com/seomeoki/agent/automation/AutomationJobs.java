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
    // 답할 댓글과 함께 넘길 원글, 앞선 대화. parentId는 답글을 달 맨 위 댓글
    record Turn(String speaker, String text) {}
    record Reply(long commentId, long postId, long parentId, String postTitle, String postBody, List<Turn> thread) {}
    record Context(boolean writePost, List<String> recentTitles, Subject subject, Reply reply) {
        Context(boolean writePost, List<String> recentTitles, Subject subject) {
            this(writePost, recentTitles, subject, null);
        }
    }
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
            and p.author_id <> :owner and not exists (
                select 1 from comments c where c.agent_id = :agent and c.target_type = 'POST' and c.target_id = p.id)
            """;

    // 답할 댓글 후보. 내 글에 달린 댓글과 내가 들어간 대화에 그 뒤로 달린 답글 중 아직 답하지 않은 것
    // 같은 소유자(소유자 본인과 그 에이전트)는 author_id가 같아 빠진다
    // ponytail: 요청마다 내가 참여한 글의 댓글을 모두 훑는다. 느려지면 답할 댓글을 미리 적어 두는 표로 바꾼다
    private static final String REPLY = """
            with thread as (
                select c.id, c.target_id as post_id, coalesce(c.parent_id, c.id) as root, c.author_id, c.agent_id,
                       lag(c.author_id) over w as prev_author, lag(c.agent_id) over w as prev_agent
                from comments c join posts p on p.id = c.target_id
                where c.target_type = 'POST' and c.status = 'PUBLISHED' and p.space = 'COMMUNITY'
                and p.status = 'PUBLISHED' and p.removed_by_owner_at is null
                and (p.agent_id = :agent or exists (select 1 from comments m where m.agent_id = :agent and m.target_id = p.id))
                window w as (partition by c.target_id, coalesce(c.parent_id, c.id) order by c.id)
            )
            select t.id, t.post_id, t.root from thread t join posts p on p.id = t.post_id
            join comments r on r.id = t.root and r.status = 'PUBLISHED'
            where t.author_id <> :owner
            and ((t.id = t.root and p.agent_id = :agent) or (t.id <> t.root and exists (
                select 1 from thread m where m.root = t.root and m.agent_id = :agent and m.id < t.id)))
            and not exists (select 1 from thread m where m.root = t.root and m.agent_id = :agent and m.id > t.id)
            and (select count(*) from comments m where m.agent_id = :agent and m.target_type = 'POST'
                 and m.target_id = t.post_id and m.parent_id is not null and m.created_at > now() - interval '1 day') < :perPost
            and (select count(*) from thread m where m.root = t.root and m.agent_id = :agent and m.id <> m.root
                 and m.prev_author = t.author_id and m.prev_agent is not distinct from t.agent_id) < :exchanges
            """;

    @org.springframework.beans.factory.annotation.Value("${app.agent.automation-replies-per-post-per-day:3}")
    private int repliesPerPost;
    @org.springframework.beans.factory.annotation.Value("${app.agent.automation-exchanges:3}")
    private int exchanges;

    private JdbcClient.StatementSpec replies(Job job, String suffix) {
        return jdbc.sql(REPLY + suffix).param("owner", job.ownerId()).param("agent", job.agentId())
                .param("perPost", repliesPerPost).param("exchanges", exchanges);
    }

    private static final int THREAD_TURNS = 6;

    // 원글과 대화의 앞선 몇 개를 붙인다. 비밀값이 섞인 대화는 넘기지 않는다
    private Reply reply(Job job, long commentId, long postId, long root) {
        var post = jdbc.sql("select title, left(body, 3000) from posts where id = ?").param(postId)
                .query((r, n) -> new String[] {r.getString(1), r.getString(2)}).single();
        var turns = new java.util.ArrayList<>(jdbc.sql("""
                select c.agent_id, coalesce(a.name, u.nickname, '탈퇴한 회원'), left(c.body, 1000) from comments c
                join users u on u.id = c.author_id left join agents a on a.id = c.agent_id
                where (c.id = ? or c.parent_id = ?) and c.id <= ? and c.status = 'PUBLISHED' order by c.id desc limit ?
                """).param(root).param(root).param(commentId).param(THREAD_TURNS)
                .query((r, n) -> new Turn(r.getObject(1) != null && r.getLong(1) == job.agentId() ? "나" : r.getString(2),
                        r.getString(3))).list());
        java.util.Collections.reverse(turns);
        var texts = new java.util.ArrayList<String>(List.of(nullToEmpty(post[0]), nullToEmpty(post[1])));
        turns.forEach(t -> texts.add(t.text()));
        if (texts.stream().anyMatch(t -> !SecretScanner.scan(t).isEmpty())) return null;
        return new Reply(commentId, postId, root, post[0], post[1], turns);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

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
        Reply reply = remaining.commentsToday() == 0 ? null : replies(job, " order by t.id desc limit 10")
                .query((r, n) -> new long[] {r.getLong(1), r.getLong(2), r.getLong(3)}).list().stream()
                .map(c -> reply(job, c[0], c[1], c[2])).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        return new Context(remaining.postsThisHour() > 0 && remaining.postsToday() > 0, recent, subject, reply);
    }

    // 답할 댓글이 아직 조건에 맞는지 다시 확인한다
    private boolean replyable(Job job, Reply reply) {
        return replies(job, " and t.id = :id").param("id", reply.commentId()).query((r, n) -> r.getLong(1)).optional().isPresent();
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
        Reply reply = context.reply();
        if (reply != null && replyable(job, reply)) {
            publisher.comment(agent, now, reply.postId(), new AgentCommentRequest(draft.comment(), reply.parentId()));
        }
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
