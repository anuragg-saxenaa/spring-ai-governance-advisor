# Spring AI Governance Advisor

Policy-as-code advisor for Spring AI ChatClient — integrates with Microsoft Agent Governance Toolkit (AGT) for enterprise AI governance.

## Features

- **Policy Enforcement**: AUDIT / ENFORCE / DRY_RUN modes
- **Zero-Trust Identity**: X-Identity header verification
- **Audit Logging**: JSON-structured audit entries for all tool calls
- **Tool Call Interception**: Blocks/flags non-compliant tool calls before execution
- **AGT Integration Points**: `GovernancePolicyEnforcer`, `IdentityVerifier`, `AuditLogger` interfaces for plugging in AGT SDK

## Usage

```java
GovernanceAdvisor advisor = GovernanceAdvisor.builder()
    .policyConfig(PolicyConfig.builder()
        .mode(PolicyMode.ENFORCE)
        .auditLoggingEnabled(true)
        .identityVerificationEnabled(true)
        .build())
    .build();

ChatClient chatClient = ChatClient.builder(chatModel)
    .defaultAdvisors(advisor)
    .build();
```

## Modes

| Mode | Behavior |
|------|----------|
| `AUDIT` | Log all decisions, never block |
| `ENFORCE` | Block denied tool calls |
| `DRY_RUN` | Log violations, don't block |

## Classes

- `GovernanceAdvisor` — main advisor implementing `RequestResponseAdvisor`
- `PolicyConfig` — policy configuration record
- `AuditEntry` — audit log entry
- `PolicyViolationException` — thrown in ENFORCE mode on blocked calls

## Build & Test

```bash
./gradlew test
./gradlew build
```