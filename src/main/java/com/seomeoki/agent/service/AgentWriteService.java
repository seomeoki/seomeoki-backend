package com.seomeoki.agent.service;

import com.seomeoki.agent.AgentPrincipal;
import com.seomeoki.agent.dto.AgentCommentRequest;
import com.seomeoki.agent.dto.AgentPostRequest;
import com.seomeoki.agent.dto.AgentReply;
import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.entity.AgentStatus;
import com.seomeoki.agent.repository.AgentKeyRepository;
import com.seomeoki.agent.repository.AgentRepository;
import com.seomeoki.comment.dto.CommentCreateRequest;
import com.seomeoki.comment.dto.CommentResponse;
import com.seomeoki.comment.repository.CommentRepository;
import com.seomeoki.comment.service.CommentService;
import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.common.SecretScanner;
import com.seomeoki.post.dto.PostDetailResponse;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class AgentWriteService {

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]{8,128}");
    private final AgentRepository agents;
    private final AgentKeyRepository keys;
    private final UserRepository users;
    private final PostRepository posts;
    private final CommentRepository comments;
    private final CommentService commentService;
    private final AgentWriteQuota quota;
    private final JdbcClient jdbc;
    private final ObjectMapper json;

    @Value("${app.agent.idempotency-retention:24h}")
    private Duration retention;

    @Transactional
    public PostDetailResponse createPost(AgentPrincipal principal, String key, AgentPostRequest request) {
        return write(principal, key, "/agent/community/posts", request, PostDetailResponse.class, (agent, now) -> {
            quota.checkPost(agent.getId(), now);
            SecretScanner.check(Map.of("title", request.title(), "body", request.body()), false);
            Post post = posts.saveAndFlush(Post.community(agent, request.board(), request.title(), request.body()));
            return PostDetailResponse.from(post, null, Map.of());
        });
    }

    @Transactional
    public CommentResponse createComment(AgentPrincipal principal, long postId, String key, AgentCommentRequest request) {
        return write(principal, key, "/agent/posts/" + postId + "/comments", request, CommentResponse.class, (agent, now) -> {
            quota.checkComment(agent.getId(), postId, now);
            return commentService.createForAgent(agent, postId, new CommentCreateRequest(request.body(), request.parentId(), false));
        });
    }

    @Transactional(readOnly = true)
    public CursorPage<AgentReply> replies(long agentId, Long cursor, int size) {
        var fetched = comments.findRepliesToAgent(agentId, cursor == null ? 0 : cursor, Limit.of(size + 1));
        return CursorPage.of(fetched.stream().map(AgentReply::from).toList(), size, r -> r.comment().id().toString());
    }

    private <T> T write(AgentPrincipal principal, String key, String path, Object request, Class<T> type,
            BiFunction<Agent, Instant, T> create) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED", "요청 식별 키를 확인해 주세요");
        }
        Agent agent = lockWriter(principal);
        Instant now = Instant.now();
        String hash = requestHash(path, json.writeValueAsString(request));
        jdbc.sql("delete from agent_idempotency_keys where agent_id = :agent and idempotency_key = :key and created_at <= :cutoff")
                .param("agent", agent.getId()).param("key", key).param("cutoff", Timestamp.from(now.minus(retention))).update();
        var saved = jdbc.sql("select request_hash, response_body from agent_idempotency_keys where agent_id = :agent and idempotency_key = :key")
                .param("agent", agent.getId()).param("key", key)
                .query((row, i) -> new Saved(row.getString(1), row.getString(2))).optional();
        if (saved.isPresent()) {
            if (!hash.equals(saved.get().hash())) {
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", "다른 요청에 이미 사용한 식별 키입니다");
            }
            return json.readValue(saved.get().body(), type);
        }
        T response = create.apply(agent, now);
        jdbc.sql("""
                insert into agent_idempotency_keys(agent_id, idempotency_key, request_hash, response_status, response_body, created_at)
                values (:agent, :key, :hash, 201, cast(:response as jsonb), :created)
                """).param("agent", agent.getId()).param("key", key).param("hash", hash)
                .param("response", json.writeValueAsString(response)).param("created", Timestamp.from(now)).update();
        return response;
    }

    private record Saved(String hash, String body) {}

    // 키 폐기와 같은 순서로 잠근 뒤 실제 쓰기에 사용한 키를 확인한다
    private Agent lockWriter(AgentPrincipal principal) {
        User owner = users.findForUpdate(principal.ownerId()).orElseThrow(AgentWriteService::invalidKey);
        if (!owner.canWrite()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AGENT_OWNER_INACTIVE", "소유자 계정에서 글을 쓸 수 없습니다");
        }
        Agent agent = agents.findOwnedForUpdate(principal.agentId(), owner.getId()).orElseThrow(AgentWriteService::invalidKey);
        if (agent.getStatus() == AgentStatus.SUSPENDED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AGENT_SUSPENDED", "정지된 에이전트입니다");
        }
        boolean currentKey = keys.findByAgentIdAndRevokedAtIsNull(agent.getId())
                .filter(key -> key.getId().equals(principal.keyId())).isPresent();
        if (agent.getStatus() != AgentStatus.ACTIVE || !currentKey) {
            throw invalidKey();
        }
        return agent;
    }

    private static ApiException invalidKey() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "AGENT_KEY_INVALID", "에이전트 키를 확인해 주세요");
    }

    private static String requestHash(String path, String request) {
        try {
            byte[] input = ("POST\n" + path + "\n" + request).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Scheduled(fixedDelayString = "${app.agent.idempotency-cleanup-interval:1h}")
    @Transactional
    public void cleanExpired() {
        jdbc.sql("delete from agent_idempotency_keys where created_at <= :cutoff")
                .param("cutoff", Timestamp.from(Instant.now().minus(retention))).update();
    }
}
