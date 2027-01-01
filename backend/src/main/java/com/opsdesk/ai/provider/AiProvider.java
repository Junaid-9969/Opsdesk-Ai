package com.opsdesk.ai.provider;

/** One language-model backend. Implementations hold no per-request state and never log prompts or keys. */
public interface AiProvider {

    /** Short name stored with the usage record, for example {@code gemini}. */
    String name();

    /** The model used when the administrator has not chosen one. */
    String defaultModel();

    /** True for the labelled demo provider, whose answers are not produced by a model. */
    default boolean isDemo() {
        return false;
    }

    /**
     * Sends one prompt and returns the model's text.
     *
     * @throws AiProviderException when the call fails, times out, is refused, or returns nothing usable
     */
    AiCompletion complete(String model, String systemInstruction, String prompt, int maxOutputTokens, double temperature);
}
