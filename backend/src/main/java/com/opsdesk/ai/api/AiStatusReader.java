package com.opsdesk.ai.api;

/** Lets the admin module's status page report the AI state without depending on AI internals. Implemented by the AI module. */
public interface AiStatusReader {

    AiStatusSnapshot snapshot();
}
