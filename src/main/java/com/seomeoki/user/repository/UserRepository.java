package com.seomeoki.user.repository;

import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByNicknameAndStatusNot(String nickname, UserStatus status);

    boolean existsByNicknameAndIdNot(String nickname, Long id);

    List<User> findByNicknameInAndStatusNot(Collection<String> nicknames, UserStatus status);
}
