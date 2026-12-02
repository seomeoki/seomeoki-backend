package com.seomeoki.auth.config;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserRole;
import com.seomeoki.user.entity.UserStatus;
import com.seomeoki.user.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

// 세션의 회원을 요청마다 DB에서 확인해 제한, 탈퇴, 역할 변경을 바로 반영한다
// ponytail: 로그인 요청마다 회원 조회 한 번, 느려지면 짧은 캐시를 둔다
class CurrentUserFilter extends OncePerRequestFilter {

    static final String WRITE = "WRITE";

    private final UserRepository userRepository;

    CurrentUserFilter(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser loginUser) {
            User user = userRepository.findById(loginUser.id()).filter(u -> !u.isWithdrawn()).orElse(null);
            if (user == null) {
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
            } else {
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(new UsernamePasswordAuthenticationToken(loginUser, null, authorities(user)));
                SecurityContextHolder.setContext(context);
            }
        }
        chain.doFilter(request, response);
    }

    private List<GrantedAuthority> authorities(User user) {
        List<GrantedAuthority> list = new ArrayList<>();
        // 제한된 운영자는 회원 권한만 남겨 운영 API와 쓰기를 모두 막는다
        if (user.getStatus() == UserStatus.ACTIVE) {
            list.add(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
            list.add(new SimpleGrantedAuthority(WRITE));
        } else {
            list.add(new SimpleGrantedAuthority("ROLE_" + UserRole.MEMBER.name()));
        }
        return list;
    }
}
