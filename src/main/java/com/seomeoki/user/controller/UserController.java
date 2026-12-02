package com.seomeoki.user.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.user.dto.OnboardingRequest;
import com.seomeoki.user.dto.ProfileResponse;
import com.seomeoki.user.dto.ProfileUpdateRequest;
import com.seomeoki.user.dto.WithdrawRequest;
import com.seomeoki.user.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PutMapping("/me/onboarding")
    public ProfileResponse onboard(@AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody OnboardingRequest request) {
        return userService.onboard(loginUser.id(), request);
    }

    @PatchMapping("/me")
    public ProfileResponse update(@AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody ProfileUpdateRequest request) {
        return userService.updateProfile(loginUser.id(), request);
    }

    // 탈퇴 후 이 세션과 쿠키를 정리한다. 다른 기기의 세션은 다음 요청 때 CurrentUserFilter가 끊는다
    @DeleteMapping("/me")
    public ResponseEntity<Void> withdraw(@AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody WithdrawRequest request, HttpServletRequest httpRequest,
            HttpServletResponse httpResponse, Authentication authentication) {
        userService.withdraw(loginUser.id(), request);
        new SecurityContextLogoutHandler().logout(httpRequest, httpResponse, authentication);
        new CookieClearingLogoutHandler("SESSION", "XSRF-TOKEN").logout(httpRequest, httpResponse, authentication);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{nickname}")
    public ProfileResponse profile(@AuthenticationPrincipal LoginUser loginUser, @PathVariable String nickname) {
        return userService.getProfile(nickname, loginUser == null ? null : loginUser.id());
    }
}
