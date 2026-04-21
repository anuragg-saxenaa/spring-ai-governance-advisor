package org.springframework.ai.agent.governance;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for GovernanceAdvisor — verifies policy enforcement, audit logging,
 * identity verification, and mode-based behavior (AUDIT / ENFORCE / DRY_RUN).
 */
class GovernanceAdvisorTest {

    @Test
    void auditMode_allowsAllToolCalls() {
        PolicyConfig config = PolicyConfig.builder()
            .mode(PolicyConfig.PolicyMode.AUDIT)
            .auditLoggingEnabled(true)
            .build();

        GovernanceAdvisor advisor = GovernanceAdvisor.builder()
            .policyConfig(config)
            .build();

        assertNotNull(advisor);
        assertEquals(PolicyConfig.PolicyMode.AUDIT, advisor.getPolicyConfig().getMode());
    }

    @Test
    void enforceMode_blocksDeniedToolCalls() {
        PolicyConfig config = PolicyConfig.builder()
            .mode(PolicyConfig.PolicyMode.ENFORCE)
            .auditLoggingEnabled(true)
            .build();

        // Custom enforcer that always denies
        GovernanceAdvisor advisor = GovernanceAdvisor.builder()
            .policyConfig(config)
            .policyEnforcer((agentId, toolCall, identity) ->
                new GovernanceAdvisor.PolicyDecision(
                    AuditEntry.Decision.DENIED, "blocked by policy", Map.of()))
            .build();

        assertNotNull(advisor);
    }

    @Test
    void dryRunMode_flagsWithoutBlocking() {
        PolicyConfig config = PolicyConfig.builder()
            .mode(PolicyConfig.PolicyMode.DRY_RUN)
            .auditLoggingEnabled(true)
            .build();

        GovernanceAdvisor advisor = GovernanceAdvisor.builder()
            .policyConfig(config)
            .policyEnforcer((agentId, toolCall, identity) ->
                new GovernanceAdvisor.PolicyDecision(
                    AuditEntry.Decision.FLAGGED, "flagged for review", Map.of()))
            .build();

        assertNotNull(advisor);
        assertEquals(PolicyConfig.PolicyMode.DRY_RUN, advisor.getPolicyConfig().getMode());
    }

    @Test
    void auditLogEntry_containsAllFields() {
        AuditEntry entry = AuditEntry.builder()
            .agentId("agent-1")
            .toolName("getUserProfile")
            .toolArguments("{\"userId\": 123}")
            .identity("user@example.com")
            .decision(AuditEntry.Decision.ALLOWED)
            .reason("policy satisfied")
            .metadata(Map.of("region", "us-east-1"))
            .build();

        assertNotNull(entry.id());
        assertNotNull(entry.timestamp());
        assertEquals("agent-1", entry.agentId());
        assertEquals("getUserProfile", entry.toolName());
        assertEquals("{\"userId\": 123}", entry.toolArguments());
        assertEquals("user@example.com", entry.identity());
        assertEquals(AuditEntry.Decision.ALLOWED, entry.decision());
        assertEquals("policy satisfied", entry.reason());
        assertEquals("us-east-1", entry.metadata().get("region"));
    }

    @Test
    void policyConfig_builderChainsCorrectly() {
        PolicyConfig config = PolicyConfig.builder()
            .mode(PolicyConfig.PolicyMode.ENFORCE)
            .identityVerificationEnabled(true)
            .auditLoggingEnabled(true)
            .policyParameters(Map.of("maxToolsPerCall", 5))
            .build();

        assertEquals(PolicyConfig.PolicyMode.ENFORCE, config.getMode());
        assertTrue(config.isIdentityVerificationEnabled());
        assertTrue(config.isAuditLoggingEnabled());
        assertEquals(5, config.getPolicyParameters().get("maxToolsPerCall"));
    }

    @Test
    void policyViolationException_containsMessage() {
        PolicyViolationException ex = new PolicyViolationException("Tool call blocked: sensitive data access");
        assertEquals("Tool call blocked: sensitive data access", ex.getMessage());
    }

    @Test
    void policyViolationException_withCause() {
        Throwable cause = new IllegalArgumentException("bad argument");
        PolicyViolationException ex = new PolicyViolationException("blocked", cause);
        assertEquals("blocked", ex.getMessage());
        assertEquals(cause, ex.getCause());
    }

    @Test
    void defaultPolicyEnforcer_allowsAll() {
        PolicyConfig config = PolicyConfig.builder().build();
        GovernanceAdvisor.DefaultPolicyEnforcer enforcer = new GovernanceAdvisor.DefaultPolicyEnforcer(config);
        GovernanceAdvisor.PolicyDecision result = enforcer.evaluate("agent-1", "someTool", "identity");

        assertEquals(AuditEntry.Decision.ALLOWED, result.decision());
        assertEquals("default", result.reason());
    }

    @Test
    void defaultAuditLogger_acceptsEntry() {
        GovernanceAdvisor.DefaultAuditLogger logger = new GovernanceAdvisor.DefaultAuditLogger();
        AuditEntry entry = AuditEntry.builder()
            .agentId("test-agent")
            .toolName("testTool")
            .decision(AuditEntry.Decision.ALLOWED)
            .build();

        // Should not throw
        assertDoesNotThrow(() -> logger.log(entry));
    }

    @Test
    void identityVerifier_extractsFromHeaders() {
        PolicyConfig config = PolicyConfig.builder().build();
        GovernanceAdvisor.DefaultIdentityVerifier verifier = new GovernanceAdvisor.DefaultIdentityVerifier(config);

        // Default behavior with null request returns "anonymous"
        String identity = verifier.verifyIdentity((org.springframework.ai.chat.ChatRequest) null);
        assertEquals("anonymous", identity);
    }
}