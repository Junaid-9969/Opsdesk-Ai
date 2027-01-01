package com.opsdesk.ai.provider;

/** A provider call failed. The message is safe to show: it never contains the prompt or the API key. */
public class AiProviderException extends RuntimeException {

    private final String code;
    private final boolean invalidOutput;

    public AiProviderException(String code, String message) {
        this(code, message, false, null);
    }

    public AiProviderException(String code, String message, boolean invalidOutput, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.invalidOutput = invalidOutput;
    }

    /** Short machine-readable reason stored in the usage record, for example {@code HTTP_429}. */
    public String code() {
        return code;
    }

    /** True when the provider answered but with nothing usable (empty, blocked), rather than failing. */
    public boolean invalidOutput() {
        return invalidOutput;
    }
}
