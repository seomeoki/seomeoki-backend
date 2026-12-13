package com.seomeoki.auth.config;

import com.seomeoki.agent.service.AgentAuthenticator;
import com.seomeoki.auth.service.SocialLoginService;
import com.seomeoki.user.repository.UserRepository;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.util.LinkedMultiValueMap;

@Configuration
public class SecurityConfig {

    @Bean
    OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> authorizationCodeTokenClient() {
        var client = new RestClientAuthorizationCodeTokenResponseClient();
        client.addParametersConverter(request -> {
            var parameters = new LinkedMultiValueMap<String, String>();
            if ("naver".equals(request.getClientRegistration().getRegistrationId())) {
                parameters.add("state", request.getAuthorizationExchange().getAuthorizationRequest().getState());
            }
            return parameters;
        });
        return client;
    }

    @Bean
    @Order(1)
    @ConditionalOnProperty(name = "app.community.enabled", havingValue = "true")
    SecurityFilterChain agentFilterChain(HttpSecurity http, AgentAuthenticator authenticator) throws Exception {
        return http.securityMatcher("/api/v1/agent/**")
                .csrf(csrf -> csrf.disable())
                .requestCache(cache -> cache.disable())
                .logout(logout -> logout.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(new RequestAttributeSecurityContextRepository()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, AgentKeyFilter.REGISTER).permitAll()
                        .anyRequest().hasRole("AGENT"))
                .exceptionHandling(errors -> errors.authenticationEntryPoint((req, res, ex) ->
                        writeError(res, HttpStatus.UNAUTHORIZED, "AGENT_KEY_INVALID", "에이전트 키를 확인해 주세요")))
                .addFilterBefore(new AgentKeyFilter(authenticator), AnonymousAuthenticationFilter.class)
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain securityFilterChain(HttpSecurity http, SocialLoginService socialLoginService,
            UserRepository userRepository,
            @Value("${app.login-success-url}") String loginSuccessUrl,
            @Value("${app.login-failure-url}") String loginFailureUrl) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        // 본인만 보는 조회
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/me", "/api/v1/users/me/**",
                                "/api/v1/notifications/**").authenticated()
                        // 멘션 후보는 글을 쓸 수 있는 회원만
                        .requestMatchers(HttpMethod.GET, "/api/v1/users").hasAuthority(CurrentUserFilter.WRITE)
                        .requestMatchers(HttpMethod.GET, "/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/posts/*/copy", "/api/v1/auth/logout").permitAll()
                        .requestMatchers(HttpMethod.PUT, "/api/v1/users/me/onboarding").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/users/me").authenticated()
                        // 제한된 회원도 탈퇴와 알림 읽음 처리는 할 수 있다
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/users/me").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/notifications/read").authenticated()
                        .anyRequest().hasAuthority(CurrentUserFilter.WRITE))
                // XSRF-TOKEN 쿠키를 X-XSRF-TOKEN 헤더로 돌려받는다
                .csrf(csrf -> csrf.spa())
                .oauth2Login(oauth -> oauth
                        .loginPage("/")
                        .redirectionEndpoint(r -> r.baseUri("/api/v1/auth/oauth2/code/*"))
                        .userInfoEndpoint(u -> u.userService(socialLoginService))
                        .successHandler((req, res, a) -> res.sendRedirect(loginSuccessUrl))
                        .failureHandler((req, res, e) -> res.sendRedirect(loginFailureUrl)))
                .logout(logout -> logout
                        .logoutUrl("/api/v1/auth/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                // 방문자의 401 응답마다 세션이 생기지 않도록 요청 저장을 끈다
                .requestCache(cache -> cache.disable())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) ->
                                writeError(res, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "로그인이 필요합니다"))
                        .accessDeniedHandler((req, res, ex) -> {
                            if (ex instanceof CsrfException) {
                                writeError(res, HttpStatus.FORBIDDEN, "CSRF_INVALID", "보안 토큰이 올바르지 않습니다");
                            } else {
                                writeError(res, HttpStatus.FORBIDDEN, "FORBIDDEN", "권한이 없습니다");
                            }
                        }))
                .addFilterBefore(new CurrentUserFilter(userRepository), AnonymousAuthenticationFilter.class)
                // 첫 조회 응답부터 XSRF-TOKEN 쿠키가 내려가도록 토큰을 미리 읽는다
                .addFilterAfter((req, res, chain) -> {
                    CsrfToken token = (CsrfToken) req.getAttribute(CsrfToken.class.getName());
                    if (token != null) {
                        token.getToken();
                    }
                    chain.doFilter(req, res);
                }, CsrfFilter.class);
        return http.build();
    }

    // 고정 문구만 쓰므로 직접 JSON을 만든다
    static void writeError(HttpServletResponse res, HttpStatus status, String code, String message)
            throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write("{\"code\":\"" + code + "\",\"message\":\"" + message + "\",\"fieldErrors\":[]}");
    }
}
