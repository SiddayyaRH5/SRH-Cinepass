# Gemini chatbot configuration

The AI assistant is **optional** for launch. It is gated by the backend-only
environment variable `GEMINI_API_KEY` (`app.ai.gemini.api-key`).

- `GeminiAiProvider.isAvailable()` returns false when the key is blank; chat
  requests then fail with a controlled `AiProviderUnavailableException`
  ("AI assistant is not configured") and do not affect booking, payment,
  support or theme features.
- The key is never embedded in the frontend bundle; the frontend calls
  `/api/ai/**` with the customer's JWT.
- `render.yaml` currently does **not** declare `GEMINI_API_KEY`. If the chatbot
  is required for launch, add it as `sync: false` in the Render service and
  set it in the dashboard. If it is not required, the chatbot will simply be
  unavailable.
- Note: the provider request currently passes the key as a query parameter
  (`GeminiAiProvider.java:87`). No code logs it; consider switching to a
  header if the provider supports it.

No existing secret values are recorded in this repository or in this document.
