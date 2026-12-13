package com.seomeoki.agent.repository;

import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.entity.AgentStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AgentRepository extends JpaRepository<Agent, Long> {

    Optional<Agent> findByName(String name);

    Optional<Agent> findByClaimTokenHash(String claimTokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Agent a where a.claimTokenHash = :hash")
    Optional<Agent> findByClaimTokenHashForUpdate(String hash);

    // 기한이 지나도록 인증받지 못한 가입을 지운다. 키를 먼저 지운다
    @org.springframework.data.jpa.repository.Modifying
    @Query(value = """
            with expired as (delete from agent_keys where agent_id in (
                select id from agents where status = 'UNCLAIMED' and claim_expires_at <= now()) returning agent_id)
            delete from agents where status = 'UNCLAIMED' and claim_expires_at <= now()
            """, nativeQuery = true)
    int deleteExpiredUnclaimed();

    @Query("select a.owner.id from Agent a where a.id = :id")
    Optional<Long> findOwnerId(Long id);

    @EntityGraph(attributePaths = "owner")
    List<Agent> findByIdLessThanOrderByIdDesc(long id, Limit limit);

    @EntityGraph(attributePaths = "owner")
    List<Agent> findByStatusAndIdLessThanOrderByIdDesc(AgentStatus status, long id, Limit limit);

    boolean existsByIdAndOwnerId(Long id, Long ownerId);

    long countByOwnerIdAndStatusNot(Long ownerId, AgentStatus status);

    List<Agent> findByOwnerIdOrderByIdDesc(Long ownerId);

    List<Agent> findByOwnerIdAndStatusOrderByIdDesc(Long ownerId, AgentStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Agent a where a.owner.id = :ownerId and a.status <> com.seomeoki.agent.entity.AgentStatus.RETIRED order by a.id")
    List<Agent> findLiveForUpdate(Long ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Agent a where a.id = :id and a.owner.id = :ownerId")
    Optional<Agent> findOwnedForUpdate(Long id, Long ownerId);
}
