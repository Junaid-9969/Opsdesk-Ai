package com.opsdesk.ai.api;

/**
 * Honest state of the AI capability, shown in the UI and on the status page.
 * <ul>
 *   <li>CONFIGURED: a real provider is configured and AI is enabled.
 *   <li>UNAVAILABLE: no provider is configured (or its settings are incomplete). The application works fully without AI.
 *   <li>DISABLED: an administrator switched AI off.
 *   <li>DEMO: the clearly labelled mock provider is active (tests and explicit demos only).
 * </ul>
 */
public enum AiState {
    CONFIGURED,
    UNAVAILABLE,
    DISABLED,
    DEMO
}
