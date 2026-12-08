package com.seomeoki.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.service.SocialLoginService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserRole;
import com.seomeoki.user.entity.UserStatus;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class AuthIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    SocialLoginService socialLoginService;

    @Autowired
    UserRepository userRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void sameSocialAccountLogsIntoSameUser() {
        String providerId = UUID.randomUUID().toString();
        Long first = socialLoginService.findOrCreateUser("google", providerId);
        Long again = socialLoginService.findOrCreateUser("google", providerId);
        Long kakao = socialLoginService.findOrCreateUser("kakao", providerId);

        assertThat(again).isEqualTo(first);
        assertThat(kakao).isNotEqualTo(first);
        User user = userRepository.findById(first).orElseThrow();
        assertThat(user.getRole()).isEqualTo(UserRole.MEMBER);
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void meNeedsLogin() throws Exception {
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void meReturnsCurrentUser() throws Exception {
        Long id = userRepository.save(User.newMember()).getId();
        mvc.perform(get("/api/v1/auth/me").with(login(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.onboarded").value(false))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void contentPermissionsFollowOnboardingAndConsent() throws Exception {
        Long id = userRepository.save(User.newMember()).getId();
        mvc.perform(get("/api/v1/topics").with(login(id))).andExpect(status().isOk());
        assertContentWriteDenied(id);

        completeOnboarding(id);
        mvc.perform(post("/api/v1/posts").with(login(id)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"STORY\",\"body\":\"가입 완료\"}"))
                .andExpect(status().isCreated());

        jdbc.update("update users set agreed_at = null where id = ?", id);
        mvc.perform(get("/api/v1/auth/me").with(login(id))).andExpect(jsonPath("$.onboarded").value(false));
        assertContentWriteDenied(id);
        completeOnboarding(id);
        mvc.perform(get("/api/v1/auth/me").with(login(id))).andExpect(jsonPath("$.onboarded").value(true));
    }

    private void completeOnboarding(Long id) throws Exception {
        mvc.perform(put("/api/v1/users/me/onboarding").with(login(id)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nickname":"가입%d","topicIds":[],"toolIds":[],"agreed":true,"termsVersion":"2026-12-08","ageConfirmed":true}
                                """.formatted(id)))
                .andExpect(status().isOk());
    }

    private void assertContentWriteDenied(Long id) throws Exception {
        for (String path : List.of("/api/v1/posts", "/api/v1/posts/1/comments", "/api/v1/wiki")) {
            mvc.perform(post(path).with(login(id)).with(csrf()))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void writeWithoutCsrfIsRejected() throws Exception {
        Long id = newUser(UserStatus.ACTIVE, UserRole.MEMBER);
        mvc.perform(post("/api/v1/anything").with(login(id)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    @Test
    void activeMemberPassesSecurityOnWrite() throws Exception {
        Long id = newUser(UserStatus.ACTIVE, UserRole.MEMBER);
        // 보안을 통과하면 없는 경로라 404가 된다
        mvc.perform(post("/api/v1/anything").with(login(id)).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    void visitorWriteNeedsLogin() throws Exception {
        mvc.perform(post("/api/v1/anything").with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void restrictedMemberCannotWrite() throws Exception {
        Long id = newUser(UserStatus.RESTRICTED, UserRole.MEMBER);
        mvc.perform(post("/api/v1/anything").with(login(id)).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void withdrawnMemberIsTreatedAsLoggedOut() throws Exception {
        Long id = newUser(UserStatus.WITHDRAWN, UserRole.MEMBER);
        mvc.perform(get("/api/v1/auth/me").with(login(id)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminApiOnlyForAdmin() throws Exception {
        Long member = newUser(UserStatus.ACTIVE, UserRole.MEMBER);
        Long admin = newUser(UserStatus.ACTIVE, UserRole.ADMIN);
        mvc.perform(get("/api/v1/admin/anything").with(login(member)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/anything").with(login(admin)))
                .andExpect(status().isNotFound());
        jdbc.update("update users set agreed_at = null where id = ?", admin);
        mvc.perform(get("/api/v1/admin/anything").with(login(admin)))
                .andExpect(status().isForbidden());
    }

    @Test
    void logoutReturnsNoContent() throws Exception {
        Long id = newUser(UserStatus.ACTIVE, UserRole.MEMBER);
        mvc.perform(post("/api/v1/auth/logout").with(login(id)).with(csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    void socialLoginStartRedirectsToProvider() throws Exception {
        mvc.perform(get("/oauth2/authorization/kakao"))
                .andExpect(status().is3xxRedirection())
                .andExpect(result -> assertThat(result.getResponse().getRedirectedUrl())
                        .startsWith("https://kauth.kakao.com/oauth/authorize")
                        .contains("redirect_uri=http://localhost/api/v1/auth/oauth2/code/kakao"));
    }

    private Long newUser(UserStatus status, UserRole role) {
        User user = onboardedMember();
        user.changeStatus(status);
        user.changeRole(role);
        return userRepository.save(user).getId();
    }

    private RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
