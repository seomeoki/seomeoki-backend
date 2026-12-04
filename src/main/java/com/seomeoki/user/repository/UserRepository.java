package com.seomeoki.user.repository;

import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByNicknameAndStatusNot(String nickname, UserStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findForUpdate(Long id);

    // 멘션 후보. 닉네임 앞부분이 같은 정상 회원을 짧은 이름부터
    @Query("""
            select u from User u
            where u.status = com.seomeoki.user.entity.UserStatus.ACTIVE
              and lower(u.nickname) like lower(:prefix) escape '\\'
            order by length(u.nickname), u.nickname
            """)
    List<User> findMentionCandidates(String prefix, Limit limit);

    @Query("select u.nickname from User u where u.nickname in :names and u.status <> com.seomeoki.user.entity.UserStatus.WITHDRAWN")
    List<String> findMentionedNicknames(Collection<String> names);

    List<User> findByNicknameInAndStatusNot(Collection<String> nicknames, UserStatus status);
}
