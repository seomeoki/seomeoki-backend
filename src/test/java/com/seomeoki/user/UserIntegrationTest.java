package com.seomeoki.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.user.service.UserService;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class UserIntegrationTest extends IntegrationTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    UserService userService;

    @Test
    void topicsAndToolsAreListedInOrder() throws Exception {
        mvc.perform(get("/api/v1/topics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("study"))
                .andExpect(jsonPath("$[0].name").value("공부"));
        mvc.perform(get("/api/v1/tools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Claude"));
    }

    @Test
    void onboardingSavesNicknameTopicsAndTools() throws Exception {
        Long id = newUser();
        String nickname = nickname();
        onboard(id, nickname, "[1, 2]", "[1]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value(nickname))
                .andExpect(jsonPath("$.topics.length()").value(2))
                .andExpect(jsonPath("$.tools[0].slug").value("claude"));

        mvc.perform(get("/api/v1/auth/me").with(login(id)))
                .andExpect(jsonPath("$.onboarded").value(true));
        mvc.perform(get("/api/v1/users/" + nickname))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.topics[0].slug").value("study"));
    }

    @Test
    void onboardingRejectsBadInput() throws Exception {
        Long id = newUser();
        onboard(id, "a", "[1]", "[]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("nickname"));
        onboard(id, "공백 있음", "[1]", "[]").andExpect(status().isBadRequest());
        onboard(id, nickname(), "[999]", "[]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOPIC_NOT_FOUND"));
        onboard(id, "me", "[1]", "[]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NICKNAME_RESERVED"));
    }

    @Test
    void duplicateNicknameIsConflict() throws Exception {
        String nickname = nickname();
        onboard(newUser(), nickname, "[1]", "[]").andExpect(status().isOk());
        onboard(newUser(), nickname, "[1]", "[]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
    }

    @Test
    void profileUpdateChangesOnlyGivenFields() throws Exception {
        Long id = newUser();
        String nickname = nickname();
        onboard(id, nickname, "[1]", "[1]").andExpect(status().isOk());

        mvc.perform(patch("/api/v1/users/me").with(login(id)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bio\":\"안녕하세요\",\"toolIds\":[2,3]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value(nickname))
                .andExpect(jsonPath("$.bio").value("안녕하세요"))
                .andExpect(jsonPath("$.topics.length()").value(1))
                .andExpect(jsonPath("$.tools.length()").value(2));

        mvc.perform(patch("/api/v1/users/me").with(login(id)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileImageUrl\":\"javascript:alert(1)\"}"))
                .andExpect(status().isBadRequest());
    }

    // 닉네임은 바꿀 수 있고 이전 주소는 새 주소로 잇지 않는다. 이전 닉네임은 다른 회원이 쓸 수 있다
    @Test
    void nicknameChangeDoesNotKeepOldAddress() throws Exception {
        Long id = newUser();
        String before = nickname();
        String after = nickname();
        onboard(id, before, "[1]", "[]").andExpect(status().isOk());

        mvc.perform(patch("/api/v1/users/me").with(login(id)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"" + after + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value(after));

        mvc.perform(get("/api/v1/users/" + before))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
        mvc.perform(get("/api/v1/users/" + after))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));

        onboard(newUser(), before, "[1]", "[]").andExpect(status().isOk());
        mvc.perform(patch("/api/v1/users/me").with(login(id)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"" + before + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
    }

    // 약관 버전과 만 14세 확인은 필수이고 그대로 저장한다
    @Test
    void onboardingRequiresTermsVersionAndAge() throws Exception {
        Long id = newUser();
        String nickname = nickname();
        String base = "{\"nickname\":\"" + nickname + "\",\"topicIds\":[],\"toolIds\":[],\"agreed\":true";
        rawOnboard(id, base + ",\"ageConfirmed\":true}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("termsVersion"));
        rawOnboard(id, base + ",\"termsVersion\":\"2026-12-08\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("ageConfirmed"));
        rawOnboard(id, base + ",\"termsVersion\":\"2026-12-08\",\"ageConfirmed\":false}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("ageConfirmed"));
        assertThat(userRepository.findById(id).orElseThrow().isOnboarded()).isFalse();

        rawOnboard(id, base + ",\"termsVersion\":\"2026-12-08\",\"ageConfirmed\":true}")
                .andExpect(status().isOk());
        User saved = userRepository.findById(id).orElseThrow();
        assertThat(saved.getTermsVersion()).isEqualTo("2026-12-08");
        assertThat(saved.getAgeConfirmed()).isTrue();
    }

    private ResultActions rawOnboard(Long id, String json) throws Exception {
        return mvc.perform(put("/api/v1/users/me/onboarding").with(login(id)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    // 다른 약관 버전에 다시 동의하면 동의 시각도 그 버전 기준으로 바뀐다
    @Test
    void newTermsVersionUpdatesAgreedAt() throws Exception {
        Long id = newUser();
        String nickname = nickname();
        consent(id, nickname, "2026-12-08").andExpect(status().isOk());
        java.time.Instant first = userRepository.findById(id).orElseThrow().getAgreedAt();

        consent(id, nickname, "2026-12-08").andExpect(status().isOk());
        assertThat(userRepository.findById(id).orElseThrow().getAgreedAt()).isEqualTo(first);

        consent(id, nickname, "2027-01-01").andExpect(status().isOk());
        User updated = userRepository.findById(id).orElseThrow();
        assertThat(updated.getTermsVersion()).isEqualTo("2027-01-01");
        assertThat(updated.getAgreedAt()).isAfter(first);
    }

    private ResultActions consent(Long id, String nickname, String version) throws Exception {
        return mvc.perform(put("/api/v1/users/me/onboarding").with(login(id)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"" + nickname + "\",\"topicIds\":[],\"toolIds\":[],"
                        + "\"agreed\":true,\"termsVersion\":\"" + version + "\",\"ageConfirmed\":true}"));
    }

    @Test
    void profileUpdateNeedsOnboarding() throws Exception {
        Long id = newUser();
        mvc.perform(patch("/api/v1/users/me").with(login(id)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"bio\":\"x\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ONBOARDING_REQUIRED"));
    }

    @Test
    void unknownProfileIsNotFound() throws Exception {
        mvc.perform(get("/api/v1/users/" + nickname()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void serviceHelpersForOtherPackages() throws Exception {
        Long id = newUser();
        String nickname = nickname();
        onboard(id, nickname, "[1]", "[]").andExpect(status().isOk());

        assertThat(userService.findIdsByNicknames(List.of(nickname, "nobody_here"))).containsExactly(
                java.util.Map.entry(nickname, id));
        assertThat(userService.isAdmin(id)).isFalse();

        userService.restrict(id, "test");
        mvc.perform(post("/api/v1/anything").with(login(id)).with(csrf()))
                .andExpect(status().isForbidden());
        // 제한된 회원도 알림 읽음 처리는 보안을 통과한다
        // 알림 기능 유무와 관계없이 보안 거절(401, 403)만 아니면 된다
        mvc.perform(post("/api/v1/notifications/read").with(login(id)).with(csrf()))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
        userService.unrestrict(id);
        mvc.perform(post("/api/v1/anything").with(login(id)).with(csrf()))
                .andExpect(status().isNotFound());
    }

    private ResultActions onboard(Long id, String nickname, String topicIds, String toolIds) throws Exception {
        return mvc.perform(put("/api/v1/users/me/onboarding").with(login(id)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"" + nickname + "\",\"topicIds\":" + topicIds
                        + ",\"toolIds\":" + toolIds + ",\"agreed\":true,\"termsVersion\":\"2026-12-08\",\"ageConfirmed\":true}"));
    }

    private Long newUser() {
        return userRepository.save(User.newMember()).getId();
    }

    private static String nickname() {
        return "회원_" + System.nanoTime() % 100000 + SEQ.incrementAndGet();
    }

    private static RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
