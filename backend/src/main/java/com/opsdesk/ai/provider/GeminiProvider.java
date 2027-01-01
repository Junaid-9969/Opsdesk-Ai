package com.opsdesk.ai.provider;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Google Gemini through the Gemini Developer API (the API behind Google AI Studio keys). The key travels in the
 * {@code x-goog-api-key} header, never in the URL, and is never logged. Retries only on 429 and 5xx answers.
 */
public class GeminiProvider implements AiProvider {

    static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com";
    static final String DEFAULT_MODEL = "gemini-2.5-flash";

    private static final Logger log = LoggerFactory.getLogger(GeminiProvider.class);

    private final RestClient client;
    private final String apiKey;
    private final int maxRetries;

    public GeminiProvider(String baseUrl, String apiKey, Duration timeout, int maxRetries) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(timeout);
        String root = baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl.trim().replaceAll("/+$", "");
        this.client = RestClient.builder().baseUrl(root).requestFactory(factory).build();
        this.apiKey = apiKey;
        this.maxRetries = Math.max(0, maxRetries);
    }

    @Override
    public String name() {
        return "gemini";
    }

    @Override
    public String defaultModel() {
        return DEFAULT_MODEL;
    }

    @Override
    public AiCompletion complete(String model, String systemInstruction, String prompt, int maxOutputTokens,
                                 double temperature) {
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", systemInstruction))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt)))),
                "generationConfig", Map.of("temperature", temperature, "maxOutputTokens", maxOutputTokens));
        int attempt = 0;
        while (true) {
            try {
                Map<?, ?> response = client.post()
                        .uri("/v1beta/models/{model}:generateContent", model)
                        .header("x-goog-api-key", apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(Map.class);
                return GeminiResponses.parse(response);
            } catch (RestClientResponseException ex) {
                int status = ex.getStatusCode().value();
                boolean retryable = status == 429 || status >= 500;
                if (retryable && attempt < maxRetries) {
                    attempt++;
                    pause(attempt);
                    continue;
                }
                log.warn("Gemini answered HTTP {}", status);
                throw new AiProviderException("HTTP_" + status, messageFor(status));
            } catch (AiProviderException ex) {
                throw ex;
            } catch (RuntimeException ex) {
                // timeouts and connection problems; the exception text could hold the URL, so only the type is kept
                log.warn("Gemini call failed: {}", ex.getClass().getSimpleName());
                throw new AiProviderException("CONNECTION", "The AI service could not be reached or took too long.", false, ex);
            }
        }
    }

    private static String messageFor(int status) {
        return switch (status) {
            case 400 -> "The AI service rejected the request (check the model name in the AI configuration).";
            case 401, 403 -> "The AI service refused the API key. Check OPSDESK_AI_API_KEY.";
            case 404 -> "The AI model was not found. Check the model name in the AI configuration.";
            case 429 -> "The AI service is busy or its quota is used up. Try again later.";
            default -> "The AI service had a problem (HTTP " + status + "). Try again later.";
        };
    }

    private static void pause(int attempt) {
        try {
            Thread.sleep(500L * attempt);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
