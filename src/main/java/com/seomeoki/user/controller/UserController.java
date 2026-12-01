package com.seomeoki.user.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.user.dto.OnboardingRequest;
import com.seomeoki.user.dto.ProfileResponse;
import com.seomeoki.user.dto.ProfileUpdateRequest;
import com.seomeoki.user.service.UserService;
import jakarta.validation.Valid;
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

    @GetMapping("/{nickname}")
    public ProfileResponse profile(@AuthenticationPrincipal LoginUser loginUser, @PathVariable String nickname) {
        return userService.getProfile(nickname, loginUser == null ? null : loginUser.id());
    }
}
