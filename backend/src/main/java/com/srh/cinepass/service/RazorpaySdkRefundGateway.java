package com.srh.cinepass.service;

import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Razorpay refund adapter.
 *
 * <p>Razorpay Java SDK 1.4.10 only exposes {@code RefundClient.create(JSONObject)}
 * and cannot set headers. Razorpay documents refund idempotency through the
 * {@code X-Refund-Idempotency} header (minimum 10 characters, alphanumerics,
 * hyphens and underscores) and treats {@code receipt} as an idempotency key as
 * well. This adapter uses the documented HTTP contract directly so one refund
 * operation has one stable provider identity across retries.</p>
 *
 * <p>Credentials stay backend-only and are never logged.</p>
 */
@Component
public class RazorpaySdkRefundGateway implements RazorpayRefundGateway {

    @Value("${razorpay.key-id:}")
    private String keyId;

    @Value("${razorpay.key-secret:}")
    private String keySecret;

    @Value("${razorpay.api-base-url:https://api.razorpay.com/v1}")
    private String apiBaseUrl;

    @Value("${razorpay.connect-timeout-ms:5000}")
    private long connectTimeoutMs;

    @Value("${razorpay.request-timeout-ms:15000}")
    private long requestTimeoutMs;

    private HttpClient client() {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(1000, connectTimeoutMs)))
                .build();
    }

    private String authorization() {
        if (keyId == null || keyId.isBlank() || keySecret == null || keySecret.isBlank()) {
            throw new IllegalStateException("Razorpay credentials are not configured");
        }
        String credentials = keyId + ":" + keySecret;
        return "Basic " + Base64.getEncoder().encodeToString(
                credentials.getBytes(StandardCharsets.UTF_8));
    }

    private String baseUrl() {
        String value = apiBaseUrl == null || apiBaseUrl.isBlank()
                ? "https://api.razorpay.com/v1" : apiBaseUrl;
        return value.replaceAll("/+$", "");
    }

    @Override
    public RefundCreationResult createRefund(
            String paymentId, long amountPaise, String currency, String internalReference) {

        if (paymentId == null || paymentId.isBlank()) {
            throw new ProviderRejectionException("The original payment ID is required");
        }
        if (amountPaise <= 0) {
            throw new ProviderRejectionException("Refund amount must be positive");
        }
        if (internalReference == null || !internalReference.matches("[A-Za-z0-9_-]{10,128}")) {
            throw new ProviderRejectionException("Invalid refund idempotency reference");
        }

        JSONObject notes = new JSONObject();
        notes.put("internal_reference", internalReference);

        JSONObject request = new JSONObject();
        request.put("amount", amountPaise);
        request.put("speed", "normal");
        request.put("receipt", internalReference);
        request.put("notes", notes);

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/payments/" + paymentId + "/refund"))
                .timeout(Duration.ofMillis(Math.max(1000, requestTimeoutMs)))
                .header("Authorization", authorization())
                .header("Content-Type", "application/json")
                .header("X-Refund-Idempotency", internalReference)
                .POST(HttpRequest.BodyPublishers.ofString(request.toString()))
                .build();

        JSONObject response = send(httpRequest);
        ProviderRefund refund = parseRefund(response, paymentId, amountPaise, currency, internalReference);
        return new RefundCreationResult(
                refund.refundId(), refund.status(), refund.amountPaise(), refund.currency(),
                refund.paymentId(), safeResponse(response));
    }

    @Override
    public String fetchRefundStatus(String refundId) {
        if (refundId == null || refundId.isBlank()) {
            return null;
        }
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/refunds/" + refundId))
                .timeout(Duration.ofMillis(Math.max(1000, requestTimeoutMs)))
                .header("Authorization", authorization())
                .GET()
                .build();
        JSONObject response = send(request);
        return response.optString("status", null);
    }

    @Override
    public List<ProviderRefund> findRefundsForPayment(String paymentId) {
        if (paymentId == null || paymentId.isBlank()) {
            return List.of();
        }
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/payments/" + paymentId + "/refunds?count=100"))
                .timeout(Duration.ofMillis(Math.max(1000, requestTimeoutMs)))
                .header("Authorization", authorization())
                .GET()
                .build();
        JSONObject response = send(request);
        JSONArray items = response.optJSONArray("items");
        List<ProviderRefund> refunds = new ArrayList<>();
        if (items == null) return refunds;

        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            String internalReference = null;
            JSONObject notes = item.optJSONObject("notes");
            if (notes != null && notes.has("internal_reference")) {
                internalReference = notes.optString("internal_reference", null);
            }
            refunds.add(new ProviderRefund(
                    item.optString("id", null),
                    item.optString("status", null),
                    item.optLong("amount", -1),
                    item.optString("currency", null),
                    item.optString("payment_id", null),
                    item.optString("receipt", null),
                    internalReference));
        }
        return refunds;
    }

    private JSONObject send(HttpRequest request) {
        try {
            HttpResponse<String> response = client().send(
                    request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            JSONObject body = parseBody(response.body());

            if (status >= 200 && status < 300) {
                return body;
            }
            if (status >= 400 && status < 500 && status != 409) {
                String description = body.optJSONObject("error") == null
                        ? "Provider rejected the refund request"
                        : body.optJSONObject("error").optString("description", "Provider rejected the refund request");
                throw new ProviderRejectionException(
                        "Razorpay rejected the request (" + status + "): "
                                + RefundStateService.sanitize(description));
            }
            // 409, 5xx, transport failures: outcome is UNKNOWN, never a definite rejection.
            throw new IllegalStateException(
                    "Razorpay refund outcome is unknown (HTTP " + status + ")");

        } catch (java.io.IOException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Razorpay refund outcome is unknown (I/O failure)");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Razorpay refund outcome is unknown (interrupted)");
        }
    }

    private JSONObject parseBody(String body) {
        try {
            return new JSONObject(body == null ? "" : body);
        } catch (RuntimeException malformed) {
            throw new IllegalStateException("Razorpay returned an unreadable response");
        }
    }

    private ProviderRefund parseRefund(
            JSONObject json, String expectedPaymentId, long expectedAmount,
            String expectedCurrency, String expectedReference) {

        String refundId = json.optString("id", null);
        if (refundId == null || refundId.isBlank()) {
            throw new IllegalStateException("Provider response did not contain a refund reference");
        }
        long amount = json.optLong("amount", -1);
        String currency = json.optString("currency", null);
        String paymentId = json.optString("payment_id", null);
        String status = json.optString("status", null);

        if (amount != expectedAmount) {
            throw new IllegalStateException("Provider refund amount mismatch");
        }
        if (expectedCurrency != null && !expectedCurrency.equalsIgnoreCase(currency)) {
            throw new IllegalStateException("Provider refund currency mismatch");
        }
        if (expectedPaymentId != null && !expectedPaymentId.equals(paymentId)) {
            throw new IllegalStateException("Provider refund payment mismatch");
        }
        if (status == null || status.isBlank()) {
            throw new IllegalStateException("Provider response did not contain a refund status");
        }
        return new ProviderRefund(
                refundId, status, amount, currency, paymentId, json.optString("receipt", null),
                expectedReference);
    }

    private String safeResponse(JSONObject json) {
        JSONObject copy = new JSONObject(json.toString());
        for (String key : List.of("key", "secret", "authorization", "auth")) {
            copy.remove(key);
        }
        String response = copy.toString();
        return response.length() > 1000 ? response.substring(0, 1000) : response;
    }
}
