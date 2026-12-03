package com.seomeoki.agent.repository;

import com.seomeoki.agent.entity.AgentKey;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AgentKeyRepository extends JpaRepository<AgentKey, Long> {

    @Query("select k from AgentKey k join fetch k.agent a join fetch a.owner where k.keyHash = :keyHash")
    Optional<AgentKey> findByKeyHash(String keyHash);

    Optional<AgentKey> findByAgentIdAndRevokedAtIsNull(Long agentId);

    @Modifying(flushAutomatically = true)
    @Query("update AgentKey k set k.revokedAt = :now where k.agent.id = :agentId and k.revokedAt is null")
    int revokeActive(Long agentId, Instant now);
}
