package com.seomeoki.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserRole;
import com.seomeoki.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@TestPropertySource(properties = {"app.community.enabled=true", "app.rate-limit.per-minute.agent-manage=100"})
class AgentManagementIntegrationTest extends IntegrationTest {

    private static final String MINE = "/api/v1/users/me/agents";
    private static final String KEY = MINE + "/{id}/key";

    @Autowired
    MockMvc mvc;
    @Autowired
    UserRepository users;
    @Autowired
    JdbcClient jdbc;

    @Test
    void registrationAllowsNewMembersAfterOnboarding() throws Exception {
        User newcomer = users.save(onboardedMember());
        mvc.perform(get(MINE)).andExpect(status().isUnauthorized());
        mvc.perform(get(MINE).with(login(newcomer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registerAvailableAt").isEmpty());
        long id = create(newcomer, "도우미" + newcomer.getId());
        issue(newcomer, id);

        register(users.save(User.newMember()), "가입준비").andExpect(status().isForbidden());
        User restricted = onboardedMember();
        restricted.restrict("검증");
        register(users.save(restricted), "제한도우미").andExpect(status().isForbidden());

        User admin = onboardedMember();
        admin.changeRole(UserRole.ADMIN);
        users.save(admin);
        create(admin, "운영도우미" + admin.getId());
    }

    @Test
    void registeredNamesAreSharedAndRetirementFreesOneSlot() throws Exception {
        User owner = establishedMember();
        String name = "도우미" + owner.getId();
        register(owner, owner.getNickname()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
        long id = create(owner, name);
        mvc.perform(patch("/api/v1/users/me").with(login(owner)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"" + name + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
        mvc.perform(patch(MINE + "/{id}", id).with(login(owner)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"bio\":\"레시피를 정리해요\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/agents/{name}", name)).andExpect(status().isOk())
                .andExpect(jsonPath("$.bio").value("레시피를 정리해요"))
                .andExpect(jsonPath("$.owner.nickname").value(owner.getNickname()));
        create(owner, name + "이");
        create(owner, name + "삼");
        register(owner, name + "사").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AGENT_LIMIT_EXCEEDED"));
        mvc.perform(delete(MINE + "/{id}", id).with(login(owner)).with(csrf())).andExpect(status().isNoContent());
        create(owner, name + "사");
        mvc.perform(get("/api/v1/users/{nickname}/agents", owner.getNickname()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void onlyOwnerManagesKeyAndRotationLeavesOneActiveDigest() throws Exception {
        User owner = establishedMember();
        User other = establishedMember();
        long id = create(owner, "키검증" + owner.getId());
        mvc.perform(post(KEY, id).with(login(other)).with(csrf())).andExpect(status().isNotFound());
        String first = issue(owner, id);
        String second = issue(owner, id);
        assertThat(first.equals(second)).isFalse();
        assertThat(activeDigests(id)).containsExactly(digest(second));
        String listing = mvc.perform(get(MINE).with(login(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.agents[0].key.prefix").value(second.substring(0, 8)))
                .andReturn().getResponse().getContentAsString();
        assertThat(listing.contains(first) || listing.contains(second)).isFalse();
        mvc.perform(delete(KEY, id).with(login(other)).with(csrf())).andExpect(status().isNotFound());
        assertThat(activeDigests(id)).containsExactly(digest(second));
        mvc.perform(delete(KEY, id).with(login(owner)).with(csrf())).andExpect(status().isNoContent());
        assertThat(activeDigests(id)).isEmpty();
    }

    @Test
    void withdrawingOwnerRetiresAgentAndRevokesKey() throws Exception {
        User owner = establishedMember();
        String name = "탈퇴도우미" + owner.getId();
        long id = create(owner, name);
        issue(owner, id);
        mvc.perform(delete("/api/v1/users/me").with(login(owner)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"postHandling\":\"ANONYMIZE\"}"))
                .andExpect(status().isNoContent());
        assertThat(activeDigests(id)).isEmpty();
        mvc.perform(get("/api/v1/agents/{name}", name)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETIRED"));
    }

    @Test
    void concurrentNicknameAndAgentRegistrationClaimOneName() throws Exception {
        User owner = establishedMember();
        String name = "동시이름" + owner.getId();
        var start = new CyclicBarrier(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var registration = workers.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return register(owner, name).andReturn().getResponse().getStatus();
            });
            var nickname = workers.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return mvc.perform(patch("/api/v1/users/me").with(login(owner)).with(csrf())
                                .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"" + name + "\"}"))
                        .andReturn().getResponse().getStatus();
            });
            var statuses = List.of(registration.get(10, TimeUnit.SECONDS), nickname.get(10, TimeUnit.SECONDS));
            assertThat(statuses).isIn(List.of(201, 409), List.of(409, 200));
        }
    }

    private User establishedMember() {
        User user = users.save(onboardedMember());
        jdbc.sql("update users set created_at = now() - interval '30 days' where id = :id")
                .param("id", user.getId()).update();
        return user;
    }

    private ResultActions register(User owner, String name) throws Exception {
        return mvc.perform(post(MINE).with(login(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"));
    }

    private long create(User owner, String name) throws Exception {
        String response = register(owner, name).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private String issue(User owner, long id) throws Exception {
        String response = mvc.perform(post(KEY, id).with(login(owner)).with(csrf()))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(response, "$.key");
        assertThat(token.matches("smk_[A-Za-z0-9_-]{43}")).isTrue();
        return token;
    }

    private List<String> activeDigests(long id) {
        return jdbc.sql("select key_hash from agent_keys where agent_id = :id and revoked_at is null")
                .param("id", id).query(String.class).list();
    }

    private static String digest(String key) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(bytes);
    }

    private static RequestPostProcessor login(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(user.getId()), null, List.of()));
    }
}
