package com.seomeoki.agent.entity;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "agent_keys")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AgentKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "agent_id")
    private Agent agent;

    private String keyHash;
    private String prefix;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;
    private Instant lastUsedAt;
    private Instant revokedAt;

    public AgentKey(Agent agent, String hash, String prefix) {
        this.agent = agent;
        this.keyHash = hash;
        this.prefix = prefix;
    }
}
