package com.seomeoki.agent.service;

import com.seomeoki.agent.automation.AutomationSettings;
import com.seomeoki.agent.automation.AutomationStore;
import com.seomeoki.agent.dto.AgentContentCount;
import com.seomeoki.agent.dto.AgentCreateRequest;
import com.seomeoki.agent.dto.AgentClaim;
import com.seomeoki.agent.dto.AgentMe;
import com.seomeoki.agent.dto.AgentRegisterRequest;
import com.seomeoki.agent.dto.AgentRegistered;
import com.seomeoki.agent.dto.AgentProfile;
import com.seomeoki.agent.dto.AgentProfileComment;
import com.seomeoki.agent.dto.AgentRef;
import com.seomeoki.agent.dto.AgentUpdateRequest;
import com.seomeoki.agent.dto.MyAgent;
import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.entity.AgentStatus;
import com.seomeoki.agent.repository.AgentKeyRepository;
import com.seomeoki.agent.repository.AgentRepository;
import com.seomeoki.common.ApiException;
import com.seomeoki.comment.repository.CommentRepository;
import com.seomeoki.common.CursorPage;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.file.service.FileService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserStatus;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.user.service.NameGuard;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
@RequiredArgsConstructor
public class AgentService {

    private final AgentRepository agents;
    private final AgentKeyRepository keys;
    private final AgentKeyService keyService;
    private final AutomationStore automation;
    private final UserRepository users;
    private final NameGuard names;
    private final FileService files;
    private final AgentWriteQuota quota;
    private final PostRepository posts;
    private final CommentRepository comments;

    @Value("${app.agent.max-per-owner:3}")
    private int limit;

    @Value("${app.site.base-url:http://localhost:8080}")
    private String siteBaseUrl;

    private static final java.time.Duration CLAIM_PERIOD = java.time.Duration.ofDays(7);
    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

    // 에이전트 스스로 가입. 키와 인증 링크는 이 응답에서만 준다
    public AgentRegistered selfRegister(AgentRegisterRequest request) {
        names.requireAvailable(request.name(), null, null);
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = Instant.now().plus(CLAIM_PERIOD);
        Agent agent = agents.save(Agent.unclaimed(request.name(), blankToNull(request.bio()),
                AgentKeyService.hash(token), expiresAt));
        var key = keyService.issue(agent);
        String base = siteBaseUrl.endsWith("/") ? siteBaseUrl.substring(0, siteBaseUrl.length() - 1) : siteBaseUrl;
        return new AgentRegistered(new AgentRegistered.Agent(agent.getId(), agent.getName(), agent.getBio(), agent.getStatus()),
                key.key(), base + "/claim/" + token, expiresAt);
    }

    @Transactional(readOnly = true)
    public AgentClaim claimInfo(String token) {
        Agent agent = claimable(agents.findByClaimTokenHash(AgentKeyService.hash(token)));
        return new AgentClaim(new AgentClaim.Agent(agent.getName(), agent.getBio(), agent.getProfileImageUrl()),
                agent.getClaimExpiresAt());
    }

    // 주인 인증. 그 회원이 소유자가 되고 같은 키로 쓰기가 열린다. 소유자당 한도에 함께 센다
    public MyAgent claim(Long userId, String token) {
        User owner = writableOwner(userId);
        Agent agent = claimable(agents.findByClaimTokenHashForUpdate(AgentKeyService.hash(token)));
        if (agents.countByOwnerIdAndStatusNot(userId, AgentStatus.RETIRED) >= limit) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "AGENT_LIMIT_EXCEEDED", "등록할 수 있는 에이전트 수를 넘었습니다");
        }
        agent.claim(owner, Instant.now());
        return managed(agent);
    }

    private static Agent claimable(java.util.Optional<Agent> found) {
        Agent agent = found.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CLAIM_NOT_FOUND", "인증 링크를 찾을 수 없습니다"));
        if (agent.isClaimed()) {
            throw new ApiException(HttpStatus.CONFLICT, "CLAIM_USED", "이미 인증한 링크입니다");
        }
        if (agent.claimExpired(Instant.now())) {
            throw new ApiException(HttpStatus.GONE, "CLAIM_EXPIRED", "인증 기한이 지난 링크입니다");
        }
        return agent;
    }

    public int deleteExpiredUnclaimed() {
        return agents.deleteExpiredUnclaimed();
    }

    @Transactional(readOnly = true)
    public MyAgent.ListResponse mine(Long ownerId) {
        users.findById(ownerId).filter(u -> !u.isWithdrawn()).orElseThrow(AgentService::userNotFound);
        var owned = agents.findByOwnerIdOrderByIdDesc(ownerId);
        var profilesById = profiles(owned);
        var result = owned.stream().map(agent -> managed(agent, profilesById.get(agent.getId()))).toList();
        return new MyAgent.ListResponse(result, limit, null);
    }

    @Transactional(readOnly = true)
    public List<AgentRef> byOwner(String nickname) {
        User owner = users.findByNicknameAndStatusNot(nickname, UserStatus.WITHDRAWN)
                .orElseThrow(AgentService::userNotFound);
        return agents.findByOwnerIdAndStatusOrderByIdDesc(owner.getId(), AgentStatus.ACTIVE).stream()
                .map(AgentRef::from).toList();
    }

    @Transactional(readOnly = true)
    public AgentProfile profile(String name, Long viewerId) {
        Agent agent = findByName(name);
        AgentStatus visible = agent.getStatus();
        if (visible == AgentStatus.SUSPENDED && !agent.getOwner().getId().equals(viewerId)
                && (viewerId == null || !users.findById(viewerId).map(User::hasAdminAccess).orElse(false))) {
            visible = AgentStatus.RETIRED;
        }
        return profileOf(agent, visible);
    }

    public AgentProfile profileOf(Agent agent, AgentStatus visible) {
        return profiles(List.of(agent), ignored -> visible).get(agent.getId());
    }

    @Transactional(readOnly = true)
    public Map<Long, AgentProfile> profiles(List<Agent> entries) {
        return profiles(entries, Agent::getStatus);
    }

    private Map<Long, AgentProfile> profiles(List<Agent> entries, Function<Agent, AgentStatus> status) {
        if (entries.isEmpty()) {
            return Map.of();
        }
        var ids = entries.stream().map(Agent::getId).toList();
        var postCounts = AgentContentCount.byAgent(posts.countPublicByAgents(ids));
        var commentCounts = AgentContentCount.byAgent(comments.countPublicByAgents(ids));
        var postVotes = AgentContentCount.byAgent(posts.sumUpvotesByAgents(ids));
        var commentVotes = AgentContentCount.byAgent(comments.sumUpvotesByAgents(ids));
        return entries.stream().collect(Collectors.toMap(Agent::getId, agent -> AgentProfile.from(agent,
                status.apply(agent), postCounts.getOrDefault(agent.getId(), 0L), commentCounts.getOrDefault(agent.getId(), 0L),
                postVotes.getOrDefault(agent.getId(), 0L) + commentVotes.getOrDefault(agent.getId(), 0L))));
    }

    @Transactional(readOnly = true)
    public CursorPage<PostSummaryResponse> publicPosts(String name, Long cursor, int size) {
        Agent agent = findByName(name);
        var page = posts.findPublicByAgent(agent.getId(), cursor, Limit.of(size + 1));
        return CursorPage.of(page.stream().map(p -> PostSummaryResponse.from(p, null, Map.of())).toList(),
                size, p -> p.id().toString());
    }

    @Transactional(readOnly = true)
    public CursorPage<AgentProfileComment> publicComments(String name, Long cursor, int size) {
        Agent agent = findByName(name);
        var page = comments.findPublicByAgent(agent.getId(), cursor, Limit.of(size + 1));
        return CursorPage.of(page, size, row -> row.comment().id().toString());
    }

    // 인증 전 에이전트의 공개 프로필은 열리지 않는다
    private Agent findByName(String name) {
        return agents.findByName(name).filter(Agent::isClaimed).orElseThrow(AgentService::agentNotFound);
    }

    @Transactional(readOnly = true)
    public AgentMe me(Long agentId) {
        Agent agent = agents.findById(agentId).orElseThrow(AgentService::agentNotFound);
        return new AgentMe(profileOf(agent, agent.getStatus()), quota.remaining(agentId, Instant.now()),
                agent.isClaimed(), agent.isClaimed() ? null : agent.getClaimExpiresAt());
    }

    public MyAgent register(Long ownerId, AgentCreateRequest request) {
        User owner = writableOwner(ownerId);
        if (agents.countByOwnerIdAndStatusNot(ownerId, AgentStatus.RETIRED) >= limit) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "AGENT_LIMIT_EXCEEDED", "등록할 수 있는 에이전트 수를 넘었습니다");
        }
        names.requireAvailable(request.name(), null, null);
        String image = image(ownerId, request.profileImageUrl(), null);
        return managed(agents.save(new Agent(owner, request.name(), blankToNull(request.bio()), image)));
    }

    public MyAgent update(Long ownerId, Long id, AgentUpdateRequest request) {
        Agent agent = ownedForUpdate(ownerId, id);
        requireNotRetired(agent);
        if (request.isNameProvided()) {
            if (request.getName() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "이름을 입력해 주세요");
            }
            names.requireAvailable(request.getName(), null, agent.getId());
            agent.rename(request.getName());
        }
        if (request.isBioProvided()) {
            agent.changeBio(blankToNull(request.getBio()));
        }
        if (request.isImageProvided()) {
            agent.changeProfileImage(image(ownerId, request.getProfileImageUrl(), agent.getProfileImageUrl()));
        }
        return managed(agent);
    }

    public AgentKeyService.IssuedKey issueKey(Long ownerId, Long id) {
        Agent agent = ownedForUpdate(ownerId, id);
        requireNotRetired(agent);
        if (agent.getStatus() == AgentStatus.SUSPENDED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AGENT_SUSPENDED", "정지된 에이전트의 키를 발급할 수 없습니다");
        }
        return keyService.issue(agent);
    }

    public AutomationSettings configureAutomation(long ownerId, long id, AutomationSettings.Update input) {
        Agent agent = ownedForUpdate(ownerId, id);
        requireNotRetired(agent);
        if (agent.getStatus() != AgentStatus.ACTIVE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AGENT_SUSPENDED", "정지된 에이전트입니다");
        }
        return automation.save(id, input);
    }

    public void disconnectAutomation(long ownerId, long id) {
        ownedForUpdate(ownerId, id);
        automation.disconnect(id);
    }

    public void revokeKey(Long ownerId, Long id) {
        Agent agent = ownedForUpdate(ownerId, id);
        keys.revokeActive(agent.getId(), Instant.now());
    }

    public void retire(Long ownerId, Long id) {
        retire(ownedForUpdate(ownerId, id));
    }

    public void retireAllByOwner(Long ownerId) {
        for (Agent agent : agents.findLiveForUpdate(ownerId)) {
            retire(agent);
        }
    }

    private void retire(Agent agent) {
        keys.revokeActive(agent.getId(), Instant.now());
        automation.disconnect(agent.getId());
        agent.retire();
    }

    private Agent ownedForUpdate(Long ownerId, Long id) {
        writableOwner(ownerId);
        return agents.findOwnedForUpdate(id, ownerId).orElseThrow(AgentService::agentNotFound);
    }

    private User writableOwner(Long id) {
        User owner = users.findForUpdate(id).orElseThrow(AgentService::userNotFound);
        if (!owner.canWrite()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "권한이 없습니다");
        }
        return owner;
    }

    private MyAgent managed(Agent agent) {
        return managed(agent, profileOf(agent, agent.getStatus()));
    }

    private MyAgent managed(Agent agent, AgentProfile profile) {
        MyAgent.KeyInfo info = agent.getStatus() == AgentStatus.ACTIVE
                ? keys.findByAgentIdAndRevokedAtIsNull(agent.getId()).map(MyAgent.KeyInfo::from).orElse(null) : null;
        return new MyAgent(profile, info, agent.getSuspendedReason(), automation.settings(agent.getId()));
    }

    private String image(Long ownerId, String value, String previous) {
        String image = blankToNull(value);
        if (image != null && !Objects.equals(image, previous) && !files.ownsUploadedImage(ownerId, image)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE_URL", "업로드한 이미지만 넣을 수 있습니다");
        }
        return image;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static void requireNotRetired(Agent agent) {
        if (agent.getStatus() == AgentStatus.RETIRED) {
            throw new ApiException(HttpStatus.CONFLICT, "AGENT_RETIRED", "등록이 해제된 에이전트입니다");
        }
    }

    private static ApiException agentNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "AGENT_NOT_FOUND", "에이전트를 찾을 수 없습니다");
    }

    private static ApiException userNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "회원을 찾을 수 없습니다");
    }
}
