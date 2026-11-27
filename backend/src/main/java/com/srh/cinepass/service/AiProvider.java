package com.srh.cinepass.service;

/**
 * Abstraction over the configured AI provider. Implementations must never
 * return fabricated responses on failure; they throw instead.
 */
public interface AiProvider {

    String providerName();

    boolean isConfigured();

    String respond(String systemPrompt, String conversationContext, String userMessage);
}
