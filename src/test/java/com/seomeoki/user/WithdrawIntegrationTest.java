package com.seomeoki.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.auth.service.SocialLoginService;
import com.seomeoki.user.dto.OnboardingRequest;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserStatus;
import com.seomeoki.user.event.UserWithdrawnEvent;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.user.service.UserService;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@RecordApplicationEvents
class WithdrawIntegrationTest extends IntegrationTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    UserService userService;

    @Autowired
    SocialLoginService socialLoginService;

    @Autowired
    ApplicationEvents events;

    @Test
    void withdrawClearsProfileAndLetsSameAccountStartOver() throws Exception {
        String providerId = UUID.randomUUID().toString();
        Long id = socialLoginService.findOrCreateUser("kakao", providerId);
        String nickname = onboard(id);
        Long other = userRepository.save(User.newMember()).getId();
        String otherNickname = onboard(other);
        mvc.perform(put("/api/v1/users/" + otherNickname + "/follow").with(login(id)).with(csrf()))
                .andExpect(status().isNoContent());

        withdraw(id, "ANONYMIZE").andExpect(status().isNoContent());

        User user = userRepository.findById(id).orElseThrow();
        assertThat(user.getStatus()).isEqualTo(UserStatus.WITHDRAWN);
        assertThat(user.getNickname()).isNull();
        assertThat(user.getWithdrawnAt()).isNotNull();
        assertThat(events.stream(UserWithdrawnEvent.class))
                .containsExactly(new UserWithdrawnEvent(id, false));

        mvc.perform(get("/api/v1/auth/me").with(login(id))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/" + nickname)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/users/" + otherNickname)).andExpect(jsonPath("$.followerCount").value(0));

        // 같은 소셜 계정은 새 회원으로 가입되고 이전 닉네임을 다시 쓸 수 있다
        Long again = socialLoginService.findOrCreateUser("kakao", providerId);
        assertThat(again).isNotEqualTo(id);
        userService.onboard(again, new OnboardingRequest(nickname, Set.of(1L), Set.of(), true));
    }

    @Test
    void deleteChoiceIsPassedToListeners() throws Exception {
        Long id = userRepository.save(User.newMember()).getId();
        withdraw(id, "DELETE").andExpect(status().isNoContent());
        assertThat(events.stream(UserWithdrawnEvent.class))
                .containsExactly(new UserWithdrawnEvent(id, true));
    }

    @Test
    void restrictedMemberCanWithdraw() throws Exception {
        Long id = userRepository.save(User.newMember()).getId();
        userService.restrict(id, "test");
        withdraw(id, "ANONYMIZE").andExpect(status().isNoContent());
    }

    @Test
    void choiceIsRequiredAndVisitorIsRejected() throws Exception {
        Long id = userRepository.save(User.newMember()).getId();
        mvc.perform(delete("/api/v1/users/me").with(login(id)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("postHandling"));
        mvc.perform(delete("/api/v1/users/me").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"postHandling\":\"DELETE\"}"))
                .andExpect(status().isUnauthorized());
        assertThat(userRepository.findById(id).orElseThrow().getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    private ResultActions withdraw(Long id, String handling) throws Exception {
        return mvc.perform(delete("/api/v1/users/me").with(login(id)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"postHandling\":\"" + handling + "\"}"));
    }

    private String onboard(Long id) {
        String nickname = "탈퇴_" + System.nanoTime() % 100000 + SEQ.incrementAndGet();
        userService.onboard(id, new OnboardingRequest(nickname, Set.of(1L), Set.of(), true));
        return nickname;
    }

    private static RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
