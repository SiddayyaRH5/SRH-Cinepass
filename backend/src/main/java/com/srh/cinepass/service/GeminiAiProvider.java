package com.srh.cinepass.service;

import com.srh.cinepass.config.ResilienceConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Server-side Gemini using the official REST generateContent API via the JDK
 * HttpClient. The API key is a backend-only secret supplied through the
 * environment; it is never serialized to the frontend or logged.
 */
@Component
public class GeminiAiProvider implements AiProvider {

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final int requestTimeoutMs;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient;
    private CircuitBreaker circuitBreaker;

    public GeminiAiProvider(
            @Value("${app.ai.gemini.api-key:}") String apiKey,
            @Value("${app.ai.gemini.model:gemini-2.0-flash}") String model,
            @Value("${app.ai.gemini.base-url:https://generativelanguage.googleapis.com/v1beta/models}") String baseUrl,
            @Value("${app.ai.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${app.ai.request-timeout-ms:15000}") int requestTimeoutMs) {

        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null || model.isBlank() ? "gemini-2.0-flash" : model.trim();
        this.baseUrl = baseUrl == null || baseUrl.isBlank()
                ? "https://generativelanguage.googleapis.com/v1beta/models" : baseUrl.replaceAll("/+$", "");
        this.requestTimeoutMs = Math.max(1000, requestTimeoutMs);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(1000, connectTimeoutMs)))
                .build();
    }

    @Autowired(required = false)
    public void setCircuitBreakerRegistry(CircuitBreakerRegistry registry) {
        if (registry != null) {
            this.circuitBreaker = registry.circuitBreaker(ResilienceConfig.BREAKER_GEMINI);
        }
    }

    @Override
    public String providerName() {
        return "gemini";
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    @Override
    public String respond(String systemPrompt, String conversationContext, String userMessage) {
        if (!isConfigured()) {
            throw new AiProviderUnavailableException("The AI assistant is not configured");
        }

        // Jackson builds the JSON, so quotes/newlines in untrusted text are
        // escaped correctly and cannot break the request body.
        Map<String, Object> payload = Map.of(
                "systemInstruction", Map.of(
                        "parts", List.of(Map.of("text", systemPrompt))),
                "contents", List.of(
                        Map.of("role", "user", "parts", List.of(Map.of("text", conversationContext))),
                        Map.of("role", "model", "parts", List.of(Map.of(
                                "text", "Understood. I will follow the system instructions."))),
                        Map.of("role", "user", "parts", List.of(Map.of("text", userMessage)))),
                "generationConfig", Map.of(
                        "temperature", 0.3,
                        "maxOutputTokens", 600));

        String body;
        try {
            body = objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            throw new AiProviderUnavailableException("The AI request could not be prepared");
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/" + model + ":generateContent?key=" + apiKey))
                .timeout(Duration.ofMillis(requestTimeoutMs))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        if (circuitBreaker != null && !circuitBreaker.tryAcquirePermission()) {
            throw new AiProviderUnavailableException(
                    "The AI assistant is temporarily unavailable. Please try again shortly.");
        }
        long start = circuitBreaker == null ? 0L : circuitBreaker.getCurrentTimestamp();
        try {
            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                if (circuitBreaker != null && response.statusCode() >= 500) {
                    circuitBreaker.onError(
                            circuitBreaker.getCurrentTimestamp() - start,
                            circuitBreaker.getTimestampUnit(),
                            new RuntimeException("Gemini HTTP " + response.statusCode()));
                }
                throw new AiProviderUnavailableException(
                        "The AI provider returned an error (" + response.statusCode() + ")");
            }

            if (circuitBreaker != null) {
                circuitBreaker.onResult(
                        circuitBreaker.getCurrentTimestamp() - start,
                        circuitBreaker.getTimestampUnit(),
                        response);
            }

            JsonNode root = objectMapper.readTree(response.body());
            JsonNode candidates = root.get("candidates");
            if (candidates == null || candidates.isEmpty()) {
                throw new AiProviderUnavailableException("The AI provider did not return a response");
            }

            StringBuilder reply = new StringBuilder();
            JsonNode parts = candidates.get(0).path("content").path("parts");
            for (JsonNode part : parts) {
                JsonNode text = part.get("text");
                if (text != null && text.isString()) {
                    reply.append(text.asString());
                }
            }

            if (reply.length() == 0 || reply.toString().isBlank()) {
                throw new AiProviderUnavailableException("The AI provider returned an empty response");
            }

            return reply.toString().trim();

        } catch (AiProviderUnavailableException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AiProviderUnavailableException("The AI request was interrupted");
        } catch (Exception ex) {
            if (circuitBreaker != null) {
                circuitBreaker.onError(
                        circuitBreaker.getCurrentTimestamp() - start,
                        circuitBreaker.getTimestampUnit(),
                        ex);
            }
            throw new AiProviderUnavailableException("The AI provider could not be reached");
        }
    }
}
