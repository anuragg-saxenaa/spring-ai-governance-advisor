package org.springframework.ai.agent.governance;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Policy configuration for the governance advisor.
 * Defines what policies are active and how to enforce them.
 */
public class PolicyConfig {

    public enum PolicyMode {AUDIT, ENFORCE, DRY_RUN}

    private PolicyMode mode = PolicyMode.ENFORCE;
    private boolean identityVerificationEnabled = true;
    private boolean auditLoggingEnabled = true;
    private Map<String, Object> policyParameters = Map.of();

    public PolicyConfig() {}

    public PolicyConfig(PolicyMode mode, boolean identityVerificationEnabled,
                        boolean auditLoggingEnabled, Map<String, Object> policyParameters) {
        this.mode = mode;
        this.identityVerificationEnabled = identityVerificationEnabled;
        this.auditLoggingEnabled = auditLoggingEnabled;
        this.policyParameters = policyParameters;
    }

    public PolicyMode getMode() { return mode; }
    public boolean isIdentityVerificationEnabled() { return identityVerificationEnabled; }
    public boolean isAuditLoggingEnabled() { return auditLoggingEnabled; }
    public Map<String, Object> getPolicyParameters() { return policyParameters; }

    public static Builder builder() { return new Builder(); }

    public static class Builder {
        private PolicyMode mode = PolicyMode.ENFORCE;
        private boolean identityVerificationEnabled = true;
        private boolean auditLoggingEnabled = true;
        private Map<String, Object> policyParameters = Map.of();

        public Builder mode(PolicyMode mode) { this.mode = mode; return this; }
        public Builder identityVerificationEnabled(boolean v) { this.identityVerificationEnabled = v; return this; }
        public Builder auditLoggingEnabled(boolean v) { this.auditLoggingEnabled = v; return this; }
        public Builder policyParameters(Map<String, Object> params) { this.policyParameters = params; return this; }
        public PolicyConfig build() { return new PolicyConfig(mode, identityVerificationEnabled, auditLoggingEnabled, policyParameters); }
    }
}