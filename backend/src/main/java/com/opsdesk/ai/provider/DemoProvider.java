package com.opsdesk.ai.provider;

/** Clearly labelled stand-in for screens and tests: it makes up nothing about the ticket and calls no service. */
public class DemoProvider implements AiProvider {

    @Override
    public String name() {
        return "demo";
    }

    @Override
    public String defaultModel() {
        return "demo";
    }

    @Override
    public boolean isDemo() {
        return true;
    }

    @Override
    public AiCompletion complete(String model, String systemInstruction, String prompt, int maxOutputTokens,
                                 double temperature) {
        return new AiCompletion("[DEMO MODE] No AI model is connected, so this text was not written by an AI. "
                + "Set OPSDESK_AI_PROVIDER=gemini and an API key to get real suggestions.", null, null);
    }
}
