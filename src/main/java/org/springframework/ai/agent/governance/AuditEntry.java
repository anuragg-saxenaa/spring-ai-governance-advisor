package org.springframework.ai.agent.governance;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Represents a single audit log entry for a tool/function call.
 */
public record AuditEntry(
    String id,
    Instant timestamp,
    String agentId,
    String toolName,
    String toolArguments,
    String identity,
    Decision decision,
    String reason,
    Map<String, Object> metadata
) {
    public enum Decision { ALLOWED, DENIED, FLAGGED }

    public static Builder builder() { return new Builder(); }

    public static class Builder {
        private String id = UUID.randomUUID().toString();
        private Instant timestamp = Instant.now();
        private String agentId;
        private String toolName;
        private String toolArguments;
        private String identity;
        private Decision decision = Decision.ALLOWED;
        private String reason;
        private Map<String, Object> metadata = Map.of();

        public Builder agentId(String v) { this.agentId = v; return this; }
        public Builder toolName(String v) { this.toolName = v; return this; }
        public Builder toolArguments(String v) { this.toolArguments = v; return this; }
        public Builder identity(String v) { this.identity = v; return this; }
        public Builder decision(Decision v) { this.decision = v; return this; }
        public Builder reason(String v) { this.reason = v; return this; }
        public Builder metadata(Map<String, Object> v) { this.metadata = v; return this; }
        public AuditEntry build() { return new AuditEntry(id, timestamp, agentId, toolName, toolArguments, identity, decision, reason, metadata); }
    }
}