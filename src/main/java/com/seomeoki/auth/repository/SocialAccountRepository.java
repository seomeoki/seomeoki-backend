package com.seomeoki.auth.repository;

import com.seomeoki.auth.entity.SocialAccount;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SocialAccountRepository extends JpaRepository<SocialAccount, Long> {

    @Modifying
    @Query("delete from SocialAccount s where s.user.id = :userId")
    void deleteByUserId(Long userId);

    Optional<SocialAccount> findByProviderAndProviderUserId(String provider, String providerUserId);
}
