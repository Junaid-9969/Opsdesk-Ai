package com.opsdesk.ai.provider;

import com.opsdesk.config.OpsDeskProperties;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Builds the provider named by the server configuration, once, and says honestly when there is none. */
@Component
public class AiProviderRegistry {

    private static final Logger log = LoggerFactory.getLogger(AiProviderRegistry.class);

    private final AiProvider provider;

    public AiProviderRegistry(OpsDeskProperties properties) {
        this.provider = build(properties.ai());
    }

    /** The configured provider, or empty when AI is not configured (or its settings are incomplete). */
    public Optional<AiProvider> active() {
        return Optional.ofNullable(provider);
    }

    private static AiProvider build(OpsDeskProperties.Ai ai) {
        if (ai == null || ai.provider() == null || ai.provider().isBlank()) {
            return null;
        }
        String name = ai.provider().trim().toLowerCase();
        switch (name) {
            case "none":
                return null;
            case "mock", "demo":
                log.info("AI provider: demo mode (answers are labelled and not produced by a model)");
                return new DemoProvider();
            case "gemini":
                if (ai.apiKey() == null || ai.apiKey().isBlank()) {
                    log.warn("OPSDESK_AI_PROVIDER=gemini but OPSDESK_AI_API_KEY is empty: AI stays unavailable");
                    return null;
                }
                log.info("AI provider: gemini");
                return new GeminiProvider(ai.baseUrl(), ai.apiKey(), ai.timeout(), ai.maxRetries());
            default:
                log.warn("OPSDESK_AI_PROVIDER='{}' is not supported (use none, gemini or mock): AI stays unavailable", name);
                return null;
        }
    }
}
