package com.seomeoki.agent.service;

import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.entity.AgentKey;
import com.seomeoki.agent.repository.AgentKeyRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AgentKeyService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final AgentKeyRepository keys;

    public record IssuedKey(String key, String prefix, Instant createdAt) {
        @Override
        public String toString() {
            return "IssuedKey[prefix=" + prefix + "]";
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public IssuedKey issue(Agent lockedAgent) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = "smk_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String prefix = token.substring(0, 8);
        keys.revokeActive(lockedAgent.getId(), Instant.now());
        AgentKey saved = keys.save(new AgentKey(lockedAgent, hash(token), prefix));
        return new IssuedKey(token, prefix, saved.getCreatedAt());
    }

    public static String hash(String key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
