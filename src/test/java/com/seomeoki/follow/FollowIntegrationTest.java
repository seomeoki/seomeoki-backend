package com.seomeoki.follow;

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
import com.seomeoki.follow.service.FollowService;
import com.seomeoki.user.dto.OnboardingRequest;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.user.service.UserService;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class FollowIntegrationTest extends IntegrationTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    UserService userService;

    @Autowired
    FollowService followService;

    @Test
    void followIsIdempotentAndShownOnProfile() throws Exception {
        Member a = member();
        Member b = member();

        mvc.perform(put(followPath(b)).with(login(a.id)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(put(followPath(b)).with(login(a.id)).with(csrf())).andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/users/" + b.nickname).with(login(a.id)))
                .andExpect(jsonPath("$.followerCount").value(1))
                .andExpect(jsonPath("$.followingCount").value(0))
                .andExpect(jsonPath("$.following").value(true));
        mvc.perform(get("/api/v1/users/" + a.nickname))
                .andExpect(jsonPath("$.followingCount").value(1))
                .andExpect(jsonPath("$.following").value(false));
        assertThat(followService.followeeIds(a.id)).containsExactly(b.id);

        mvc.perform(delete(followPath(b)).with(login(a.id)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete(followPath(b)).with(login(a.id)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/users/" + b.nickname).with(login(a.id)))
                .andExpect(jsonPath("$.followerCount").value(0))
                .andExpect(jsonPath("$.following").value(false));
        assertThat(followService.followeeIds(a.id)).isEmpty();
    }

    @Test
    void cannotFollowSelfOrUnknown() throws Exception {
        Member a = member();
        mvc.perform(put(followPath(a)).with(login(a.id)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CANNOT_FOLLOW_SELF"));
        mvc.perform(put("/api/v1/users/nobody_" + SEQ.incrementAndGet() + "/follow").with(login(a.id)).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    void visitorCannotFollow() throws Exception {
        Member b = member();
        mvc.perform(put(followPath(b)).with(csrf())).andExpect(status().isUnauthorized());
    }

    private record Member(Long id, String nickname) {
    }

    private Member member() {
        Long id = userRepository.save(User.newMember()).getId();
        String nickname = "팔로우_" + System.nanoTime() % 100000 + SEQ.incrementAndGet();
        userService.onboard(id, new OnboardingRequest(nickname, Set.of(1L), Set.of(), true, "2026-12-08", true));
        return new Member(id, nickname);
    }

    private static String followPath(Member m) {
        return "/api/v1/users/" + m.nickname + "/follow";
    }

    private static RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
