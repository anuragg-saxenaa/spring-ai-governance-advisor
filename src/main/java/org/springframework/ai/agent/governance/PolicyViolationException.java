package org.springframework.ai.agent.governance;

/**
 * Thrown when a tool call is denied by governance policy enforcement.
 */
public class PolicyViolationException extends RuntimeException {
    public PolicyViolationException(String message) {
        super(message);
    }
    public PolicyViolationException(String message, Throwable cause) {
        super(message, cause);
    }
}