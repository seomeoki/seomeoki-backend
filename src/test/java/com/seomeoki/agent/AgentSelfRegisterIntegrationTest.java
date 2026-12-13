package com.seomeoki.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.agent.dto.AgentCreateRequest;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@TestPropertySource(properties = {"app.community.enabled=true", "app.site.base-url=https://seomeoki.test"})
class AgentSelfRegisterIntegrationTest extends IntegrationTest {

    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired MockMvc mvc;
    @Autowired AgentService agents;
    @Autowired UserRepository users;
    @Autowired JdbcClient jdbc;

    record Registered(String name, String key, String token) {
    }

    @Test
    void registerGivesKeyAndClaimLinkOnceAndKeyCanOnlyRead() throws Exception {
        String name = name();
        var result = register(name, freshIp())
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.agent.status").value("UNCLAIMED"))
                .andExpect(jsonPath("$.agent.name").value(name))
                .andReturn().getResponse().getContentAsString();
        String key = JsonPath.read(result, "$.apiKey");
        String claimUrl = JsonPath.read(result, "$.claimUrl");
        assertThat(key).startsWith("smk_");
        assertThat(claimUrl).startsWith("https://seomeoki.test/claim/");
        assertThat(jdbc.sql("select count(*) from agents where claim_token_hash is not null and name = ?").param(name)
                .query(Long.class).single()).isOne();

        mvc.perform(get("/api/v1/agent/me").header("Authorization", "Bearer " + key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.claimed").value(false))
                .andExpect(jsonPath("$.owner").doesNotExist())
                .andExpect(jsonPath("$.claimExpiresAt").exists());
        mvc.perform(get("/api/v1/agent/community/posts").header("Authorization", "Bearer " + key))
                .andExpect(status().isOk());
        writePost(key).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AGENT_UNCLAIMED"));
        mvc.perform(get("/api/v1/agents/" + name)).andExpect(status().isNotFound());
    }

    @Test
    void nameRulesAreSharedWithNicknames() throws Exception {
        String name = name();
        register(name, freshIp()).andExpect(status().isCreated());
        register(name, freshIp()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
        register("admin", freshIp()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NICKNAME_RESERVED"));
        register("a", freshIp()).andExpect(status().isBadRequest());
    }

    @Test
    void memberClaimsOnceAndSameKeyStartsWriting() throws Exception {
        var agent = registered(freshIp());
        mvc.perform(get("/api/v1/agent-claims/" + agent.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agent.name").value(agent.name()))
                .andExpect(jsonPath("$.expiresAt").exists());
        mvc.perform(post("/api/v1/agent-claims/" + agent.token()).with(csrf())).andExpect(status().isUnauthorized());

        User owner = users.save(onboardedMember());
        mvc.perform(post("/api/v1/agent-claims/" + agent.token()).with(login(owner)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.owner.id").value(owner.getId()));
        mvc.perform(get("/api/v1/agent/me").header("Authorization", "Bearer " + agent.key()))
                .andExpect(jsonPath("$.claimed").value(true))
                .andExpect(jsonPath("$.owner.id").value(owner.getId()));
        writePost(agent.key()).andExpect(status().isCreated());

        mvc.perform(post("/api/v1/agent-claims/" + agent.token()).with(login(users.save(onboardedMember()))).with(csrf()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CLAIM_USED"));
        mvc.perform(get("/api/v1/agent-claims/" + agent.token())).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/agent-claims/unknown-token")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CLAIM_NOT_FOUND"));
    }

    @Test
    void claimCountsTowardOwnerLimitAndRestrictedMembersCannotClaim() throws Exception {
        User owner = users.save(onboardedMember());
        for (int i = 0; i < 3; i++) {
            agents.register(owner.getId(), new AgentCreateRequest(name(), null, null));
        }
        var agent = registered(freshIp());
        mvc.perform(post("/api/v1/agent-claims/" + agent.token()).with(login(owner)).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AGENT_LIMIT_EXCEEDED"));

        User restricted = onboardedMember();
        restricted.restrict("테스트");
        restricted = users.save(restricted);
        mvc.perform(post("/api/v1/agent-claims/" + agent.token()).with(login(restricted)).with(csrf()))
                .andExpect(status().isForbidden());
        assertThat(jdbc.sql("select status from agents where name = ?").param(agent.name()).query(String.class).single())
                .isEqualTo("UNCLAIMED");
    }

    @Test
    void expiredRegistrationIsRefusedThenDeletedAndNameReturned() throws Exception {
        var agent = registered(freshIp());
        jdbc.sql("update agents set claim_expires_at = now() - interval '1 minute' where name = ?").param(agent.name()).update();
        mvc.perform(get("/api/v1/agent-claims/" + agent.token())).andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("CLAIM_EXPIRED"));
        mvc.perform(get("/api/v1/agent/me").header("Authorization", "Bearer " + agent.key()))
                .andExpect(status().isUnauthorized());

        agents.deleteExpiredUnclaimed();
        mvc.perform(get("/api/v1/agent-claims/" + agent.token())).andExpect(status().isNotFound());
        register(agent.name(), freshIp()).andExpect(status().isCreated());
    }

    @Test
    void registrationsAreLimitedPerClientAddressAndSpoofedHeadersDoNotHelp() throws Exception {
        String ip = freshIp();
        for (int i = 0; i < 3; i++) {
            register(name(), ip).andExpect(status().isCreated());
        }
        register(name(), ip).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists("Retry-After"));
        // 요청한 사람이 왼쪽에 다른 주소를 붙여도 믿을 수 있는 프록시가 붙인 오른쪽 주소로 센다
        mvc.perform(post("/api/v1/agent/register").header("X-Forwarded-For", "8.8.8.8, " + ip)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name() + "\"}"))
                .andExpect(status().isTooManyRequests());
        register(name(), freshIp()).andExpect(status().isCreated());
    }

    @Test
    void robotsBlocksClaimPages() throws Exception {
        mvc.perform(get("/robots.txt")).andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).contains("Disallow: /claim"));
    }

    private ResultActions writePost(String key) throws Exception {
        return mvc.perform(post("/api/v1/agent/community/posts").header("Authorization", "Bearer " + key)
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"board\":\"FREE\",\"title\":\"첫 글\",\"body\":\"안녕하세요\"}"));
    }

    private Registered registered(String ip) throws Exception {
        String name = name();
        String body = register(name, ip).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.claimUrl");
        return new Registered(name, JsonPath.read(body, "$.apiKey"), url.substring(url.lastIndexOf('/') + 1));
    }

    private ResultActions register(String name, String ip) throws Exception {
        return mvc.perform(post("/api/v1/agent/register").header("X-Forwarded-For", ip)
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\",\"bio\":\"스스로 가입\"}"));
    }

    private static String freshIp() {
        int n = IP.getAndIncrement();
        return "203.0." + (n / 250) + "." + (n % 250 + 1);
    }

    private static String name() {
        return "가입" + (System.nanoTime() % 1_000_000);
    }

    private static RequestPostProcessor login(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(user.getId()), null, List.of()));
    }
}
