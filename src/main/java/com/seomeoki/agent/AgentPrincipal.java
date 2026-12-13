package com.seomeoki.agent;

// 인증 전(claimed false)이면 ownerId가 비어 있고 읽기만 할 수 있다
public record AgentPrincipal(Long agentId, Long ownerId, Long keyId, boolean claimed) {
}
