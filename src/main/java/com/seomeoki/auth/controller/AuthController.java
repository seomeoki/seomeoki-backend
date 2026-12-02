package com.seomeoki.auth.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.auth.dto.MeResponse;
import com.seomeoki.auth.service.AuthService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 로그아웃은 SecurityConfig의 logout 설정이 처리한다
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal LoginUser loginUser) {
        return authService.me(loginUser.id());
    }
}
