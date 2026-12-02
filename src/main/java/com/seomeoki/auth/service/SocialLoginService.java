package com.seomeoki.auth.service;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.auth.entity.SocialAccount;
import com.seomeoki.auth.repository.SocialAccountRepository;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.Map;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 제공자 사용자 정보로 회원을 찾거나 새로 만든다
@Service
public class SocialLoginService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    private final DefaultOAuth2UserService delegate = new DefaultOAuth2UserService();
    private final SocialAccountRepository socialAccountRepository;
    private final UserRepository userRepository;

    public SocialLoginService(SocialAccountRepository socialAccountRepository, UserRepository userRepository) {
        this.socialAccountRepository = socialAccountRepository;
        this.userRepository = userRepository;
        delegate.setAttributesConverter(request -> attributes -> {
            if (!"naver".equals(request.getClientRegistration().getRegistrationId())) {
                return attributes;
            }
            if ("00".equals(attributes.get("resultcode")) && attributes.get("response") instanceof Map<?, ?> profile
                    && profile.get("id") instanceof String id && !id.isBlank()) {
                return Map.of("id", id);
            }
            throw new OAuth2AuthenticationException("invalid_user_info_response");
        });
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) {
        OAuth2User providerUser = delegate.loadUser(request);
        String provider = request.getClientRegistration().getRegistrationId();
        return new LoginUser(findOrCreateUser(provider, providerUser.getName()));
    }

    @Transactional
    public Long findOrCreateUser(String provider, String providerUserId) {
        return socialAccountRepository.findByProviderAndProviderUserId(provider, providerUserId)
                .map(account -> account.getUser().getId())
                .orElseGet(() -> {
                    User user = userRepository.save(User.newMember());
                    socialAccountRepository.save(new SocialAccount(user, provider, providerUserId));
                    return user.getId();
                });
    }
}
