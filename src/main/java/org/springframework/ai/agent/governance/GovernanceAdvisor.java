package org.springframework.ai.agent.governance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.agent.governance.AuditEntry.Decision;
import org.springframework.ai.chat.metadata.audit.AuditMetadata;
import org.springframework.ai.chat.metadata.audit.AuditUtils;
import org.springframework.ai.model.chatmetadata.usage.ChatUsageMetadata;
import org.springframework.ai.model.chatmetadata.ChatGenerationMetadata;
import org.springframework.ai.chat.ChatResponse;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolCall;
import org.springframework.ai.client.RequestResponseAdvisor;
import org.springframework.ai.client.ToolCallStatus;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * GovernanceAdvisor enforces policy-as-code on AI agent tool calls.
 * Integrates with Microsoft Agent Governance Toolkit (AGT) for policy enforcement,
 * zero-trust identity verification, and audit logging.
 *
 * <p>Supported modes:</p>
 * <ul>
 *   <li>{@code AUDIT} — logs all decisions without blocking</li>
 *   <li>{@code ENFORCE} — blocks non-compliant tool calls</li>
 *   <li>{@code DRY_RUN} — logs violations without blocking</li>
 * </ul>
 *
 * <p>Usage:</p>
 * <pre>
 * GovernanceAdvisor advisor = GovernanceAdvisor.builder()
 *     .policyConfig(PolicyConfig.builder().mode(PolicyMode.ENFORCE).build())
 *     .build();
 * ChatClient chatClient = ChatClient.builder(chatModel)
 *     .defaultAdvisors(advisor)
 *     .build();
 * </pre>
 */
public class GovernanceAdvisor implements RequestResponseAdvisor {

    private static final Logger log = LoggerFactory.getLogger(GovernanceAdvisor.class);

    private final PolicyConfig policyConfig;
    private final GovernancePolicyEnforcer policyEnforcer;
    private final AuditLogger auditLogger;
    private final IdentityVerifier identityVerifier;

    public GovernanceAdvisor(PolicyConfig policyConfig,
                              GovernancePolicyEnforcer policyEnforcer,
                              AuditLogger auditLogger,
                              IdentityVerifier identityVerifier) {
        this.policyConfig = policyConfig != null ? policyConfig : PolicyConfig.builder().build();
        this.policyEnforcer = policyEnforcer != null ? policyEnforcer : new GovernancePolicyEnforcer(this.policyConfig);
        this.auditLogger = auditLogger != null ? auditLogger : new AuditLogger();
        this.identityVerifier = identityVerifier != null ? identityVerifier : new IdentityVerifier(this.policyConfig);
    }

    @Override
    public org.springframework.ai.client.AiMessage aroundModel(
            Function<org.springframework.ai.chat.ChatRequest, org.springframework.ai.chat.ChatResponse> modelFunction,
            org.springframework.ai.chat.ChatRequest request) {

        String agentId = extractAgentId(request);
        String identity = identityVerifier.verifyIdentity(request);

        if (policyConfig.isAuditLoggingEnabled()) {
            auditLogger.logCheck(agentId, request);
        }

        // Inspect tool calls in request
        List<org.springframework.ai.chat.messages.Message> messages = request.getMessages();
        for (org.springframework.ai.chat.messages.Message message : messages) {
            if (message instanceof AssistantMessage assistantMsg) {
                for (ToolCall tc : assistantMsg.getToolCalls()) {
                    PolicyDecision decision = policyEnforcer.evaluate(agentId, tc, identity);

                    AuditEntry entry = AuditEntry.builder()
                        .agentId(agentId)
                        .toolName(tc.name())
                        .toolArguments(String.valueOf(tc.arguments()))
                        .identity(identity)
                        .decision(decision.decision())
                        .reason(decision.reason())
                        .metadata(decision.metadata())
                        .build();

                    auditLogger.log(entry);

                    if (decision.decision() == Decision.DENIED) {
                        handleViolation(agentId, tc, entry);
                    }
                }
            }
        }

        // Continue model invocation
        org.springframework.ai.chat.ChatResponse response = modelFunction.apply(request);

        // Post-execution audit: log response metadata
        if (policyConfig.isAuditLoggingEnabled() && response != null) {
            auditResponse(response, agentId);
        }

        return response;
    }

    @Override
    public org.springframework.ai.chat.ChatRequest aroundTool(
            Function<org.springframework.ai.chat.ToolCallRequest, org.springframework.ai.chat.ToolCallResult> toolFunction,
            org.springframework.ai.chat.ToolCallRequest request) {

        // Pre-tool-execution check
        String agentId = extractAgentId(request);
        String identity = identityVerifier.verifyIdentity(request);

        PolicyDecision decision = policyEnforcer.evaluate(agentId, request, identity);

        if (decision.decision() == Decision.DENIED) {
            AuditEntry entry = AuditEntry.builder()
                .agentId(agentId)
                .toolName(request.toolName())
                .toolArguments(String.valueOf(request.arguments()))
                .identity(identity)
                .decision(Decision.DENIED)
                .reason("Tool execution blocked by policy: " + decision.reason())
                .metadata(decision.metadata())
                .build();
            auditLogger.log(entry);
            handleViolation(agentId, request, entry);
        }

        return request;
    }

    private void handleViolation(String agentId, Object toolCall, AuditEntry entry) {
        switch (policyConfig.getMode()) {
            case ENFORCE -> {
                log.warn("[GovernanceAdvisor] Tool call DENIED agent={} tool={} reason={}",
                    agentId, entry.toolName(), entry.reason());
                throw new PolicyViolationException(
                    "Tool call blocked by governance policy: " + entry.reason());
            }
            case DRY_RUN, AUDIT -> {
                log.info("[GovernanceAdvisor] Tool call flagged (non-blocking) agent={} tool={}",
                    agentId, entry.toolName());
            }
        }
    }

    private void auditResponse(ChatResponse response, String agentId) {
        if (response == null || response.getMetadata() == null) return;

        ChatGenerationMetadata genMeta = response.getMetadata().getGenerationMetadata().orElse(null);
        if (genMeta != null) {
            log.info("[GovernanceAdvisor] Model response for agent={} model={}",
                agentId, genMeta.getModel());
        }

        // Propagate audit metadata
        AuditUtils.setAuditMetadata(response.getMetadata(), Map.of(
            "agentId", agentId,
            "policyMode", policyConfig.getMode().name(),
            "enforcementTime", java.time.Instant.now().toString()
        ));
    }

    private String extractAgentId(org.springframework.ai.chat.ChatRequest request) {
        if (request == null || request.getHeaders() == null) return "unknown";
        String agentId = request.getHeaders().getFirst("X-Agent-Id");
        return StringUtils.hasText(agentId) ? agentId : "agent-default";
    }

    private String extractAgentId(org.springframework.ai.chat.ToolCallRequest request) {
        if (request == null || request.headers() == null) return "unknown";
        String agentId = request.headers().getFirst("X-Agent-Id");
        return StringUtils.hasText(agentId) ? agentId : "agent-default";
    }

    // --- Inner Policy / Audit interfaces ---

    public record PolicyDecision(Decision decision, String reason, Map<String, Object> metadata) {}

    @FunctionalInterface
    public interface GovernancePolicyEnforcer {
        PolicyDecision evaluate(String agentId, Object toolCall, String identity);
        default PolicyDecision evaluate(String agentId, org.springframework.ai.chat.ToolCallRequest request, String identity) {
            return evaluate(agentId, (Object) request.toolName(), identity);
        }
    }

    @FunctionalInterface
    public interface AuditLogger {
        void log(AuditEntry entry);
        default void logCheck(String agentId, org.springframework.ai.chat.ChatRequest request) {}
    }

    @FunctionalInterface
    public interface IdentityVerifier {
        String verifyIdentity(org.springframework.ai.chat.ChatRequest request);
        default String verifyIdentity(org.springframework.ai.chat.ToolCallRequest request) {
            return verifyIdentity((org.springframework.ai.chat.ChatRequest) null);
        }
    }

    public static class DefaultPolicyEnforcer implements GovernancePolicyEnforcer {
        private final PolicyConfig config;
        public DefaultPolicyEnforcer(PolicyConfig config) { this.config = config; }
        @Override
        public PolicyDecision evaluate(String agentId, Object toolCall, String identity) {
            // Default: allow all. Plug in AGT SDK here.
            return new PolicyDecision(Decision.ALLOWED, "default", Map.of());
        }
    }

    public static class DefaultAuditLogger implements AuditLogger {
        private static final Logger log = LoggerFactory.getLogger(DefaultAuditLogger.class);
        @Override
        public void log(AuditEntry entry) {
            log.info("[Audit] id={} agent={} tool={} decision={} reason={}",
                entry.id(), entry.agentId(), entry.toolName(), entry.decision(), entry.reason());
        }
        @Override
        public void logCheck(String agentId, org.springframework.ai.chat.ChatRequest request) {
            log.info("[Audit] Pre-call check for agent={} messageCount={}",
                agentId, request != null ? request.getMessages().size() : 0);
        }
    }

    public static class DefaultIdentityVerifier implements IdentityVerifier {
        private final PolicyConfig config;
        public DefaultIdentityVerifier(PolicyConfig config) { this.config = config; }
        @Override
        public String verifyIdentity(org.springframework.ai.chat.ChatRequest request) {
            // Default: extract from headers. Plug in AGT identity service here.
            return request != null && request.getHeaders() != null
                ? request.getHeaders().getFirst("X-Identity")
                : "anonymous";
        }
    }

    // --- Builder ---

    public static Builder builder() { return new Builder(); }

    public static class Builder {
        private PolicyConfig policyConfig = PolicyConfig.builder().build();
        private GovernancePolicyEnforcer policyEnforcer = new DefaultPolicyEnforcer(policyConfig);
        private AuditLogger auditLogger = new DefaultAuditLogger();
        private IdentityVerifier identityVerifier = new DefaultIdentityVerifier(policyConfig);

        public Builder policyConfig(PolicyConfig config) {
            this.policyConfig = config;
            return this;
        }
        public Builder policyEnforcer(GovernancePolicyEnforcer enforcer) { this.policyEnforcer = enforcer; return this; }
        public Builder auditLogger(AuditLogger logger) { this.auditLogger = logger; return this; }
        public Builder identityVerifier(IdentityVerifier verifier) { this.identityVerifier = verifier; return this; }
        public GovernanceAdvisor build() {
            return new GovernanceAdvisor(policyConfig, policyEnforcer, auditLogger, identityVerifier);
        }
    }

    public PolicyConfig getPolicyConfig() { return policyConfig; }
}