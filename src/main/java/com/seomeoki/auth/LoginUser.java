package com.seomeoki.auth;

import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.user.OAuth2User;

// 세션에 저장되는 로그인 회원. 컨트롤러에서 @AuthenticationPrincipal LoginUser로 받는다
public record LoginUser(Long id) implements OAuth2User, Serializable {

    @Override
    public Map<String, Object> getAttributes() {
        return Map.of("id", id);
    }

    // 권한은 요청마다 CurrentUserFilter가 DB 기준으로 다시 정한다
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of();
    }

    @Override
    public String getName() {
        return String.valueOf(id);
    }
}
