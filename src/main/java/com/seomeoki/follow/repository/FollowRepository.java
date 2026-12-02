package com.seomeoki.follow.repository;

import com.seomeoki.follow.entity.Follow;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface FollowRepository extends JpaRepository<Follow, Long> {

    // 이미 있으면 0을 돌려준다
    @Modifying
    @Query(value = "insert into follows (follower_id, followee_id) values (:followerId, :followeeId) "
            + "on conflict do nothing", nativeQuery = true)
    int insertIgnore(Long followerId, Long followeeId);

    @Modifying
    @Query("delete from Follow f where f.followerId = :followerId and f.followeeId = :followeeId")
    int deleteByPair(Long followerId, Long followeeId);

    @Modifying
    @Query("delete from Follow f where f.followerId = :userId or f.followeeId = :userId")
    void deleteAllOf(Long userId);

    boolean existsByFollowerIdAndFolloweeId(Long followerId, Long followeeId);

    long countByFolloweeId(Long followeeId);

    long countByFollowerId(Long followerId);

    @Query("select f.followeeId from Follow f where f.followerId = :followerId")
    List<Long> findFolloweeIds(Long followerId);
}
