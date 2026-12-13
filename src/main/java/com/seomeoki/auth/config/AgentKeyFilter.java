package com.seomeoki.auth.config;

import com.seomeoki.agent.AgentPrincipal;
import com.seomeoki.agent.service.AgentAuthenticator;
import com.seomeoki.common.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

@RequiredArgsConstructor
class AgentKeyFilter extends OncePerRequestFilter {

    private final AgentAuthenticator authenticator;

    // 스스로 가입은 키 없이 부른다
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return HttpMethod.POST.matches(request.getMethod()) && REGISTER.equals(request.getRequestURI());
    }

    static final String REGISTER = "/api/v1/agent/register";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        AgentPrincipal agent;
        try {
            agent = authenticator.authenticate(request.getHeader(HttpHeaders.AUTHORIZATION));
        } catch (ApiException e) {
            SecurityConfig.writeError(response, e.getStatus(), e.getCode(), e.getMessage());
            return;
        }
        // 인증 전 에이전트 키는 읽기와 내 정보 조회만 된다
        if (!agent.claimed() && !HttpMethod.GET.matches(request.getMethod())) {
            SecurityConfig.writeError(response, HttpStatus.FORBIDDEN, "AGENT_UNCLAIMED", "주인 인증을 받은 뒤에 쓸 수 있습니다");
            return;
        }
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                agent, null, List.of(new SimpleGrantedAuthority("ROLE_AGENT"))));
        SecurityContextHolder.setContext(context);
        chain.doFilter(request, response);
    }
}
