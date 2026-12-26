
package com.srh.cinepass.service;

import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Utils;
import com.srh.cinepass.config.ResilienceConfig;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;

import org.json.JSONObject;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class RazorpayService {

    @Value("${razorpay.key-id:}")
    private String keyId;

    @Value("${razorpay.key-secret:}")
    private String keySecret;

    private CircuitBreaker circuitBreaker;

    @Autowired(required = false)
    public void setCircuitBreakerRegistry(CircuitBreakerRegistry registry) {
        if (registry != null) {
            this.circuitBreaker = registry.circuitBreaker(ResilienceConfig.BREAKER_RAZORPAY);
        }
    }

    void setCircuitBreaker(CircuitBreaker circuitBreaker) {
        this.circuitBreaker = circuitBreaker;
    }

    private RazorpayClient getClient() throws RazorpayException {

        if (keyId == null || keyId.isBlank()
                || keySecret == null || keySecret.isBlank()) {

            throw new IllegalStateException(
                    "Razorpay credentials are not configured");
        }

        return new RazorpayClient(keyId, keySecret);
    }

    // Create a Razorpay order. Amount must be in paise.
    public JSONObject createOrder(
            int amountInPaise,
            String receipt) throws RazorpayException {

        if (amountInPaise < 100) {
            throw new IllegalArgumentException(
                    "Payment amount must be at least ₹1.00 (100 paise)");
        }

        JSONObject orderRequest = new JSONObject();

        orderRequest.put("amount", amountInPaise);
        orderRequest.put("currency", "INR");
        orderRequest.put("receipt", receipt);

        if (circuitBreaker != null && !circuitBreaker.tryAcquirePermission()) {
            throw new RazorpayException(
                    "Payment gateway is temporarily unavailable. Please try again shortly.");
        }
        long start = circuitBreaker == null ? 0L : circuitBreaker.getCurrentTimestamp();
        try {
            Order order = getClient().orders.create(orderRequest);
            if (circuitBreaker != null) {
                circuitBreaker.onResult(
                        circuitBreaker.getCurrentTimestamp() - start,
                        circuitBreaker.getTimestampUnit(),
                        order);
            }
            return order.toJson();
        } catch (CallNotPermittedException ex) {
            throw new RazorpayException(
                    "Payment gateway is temporarily unavailable. Please try again shortly.");
        } catch (RazorpayException ex) {
            if (circuitBreaker != null) {
                circuitBreaker.onError(
                        circuitBreaker.getCurrentTimestamp() - start,
                        circuitBreaker.getTimestampUnit(),
                        ex);
            }
            throw ex;
        }
    }

    // Verify Razorpay's payment signature on the backend.
    public void verifyPaymentSignature(
            String orderId,
            String paymentId,
            String signature) throws RazorpayException {

        if (orderId == null || orderId.isBlank()
                || paymentId == null || paymentId.isBlank()
                || signature == null || signature.isBlank()) {

            throw new IllegalArgumentException(
                    "Payment verification details are incomplete");
        }

        if (keySecret == null || keySecret.isBlank()) {
            throw new IllegalStateException(
                    "Razorpay credentials are not configured");
        }

        JSONObject verificationData = new JSONObject();

        verificationData.put("razorpay_order_id", orderId);
        verificationData.put("razorpay_payment_id", paymentId);
        verificationData.put("razorpay_signature", signature);

        Utils.verifyPaymentSignature(
                verificationData,
                keySecret);
    }

    public void verifyPaymentCaptured(String paymentId)
            throws RazorpayException {
        verifyPaymentCaptured(paymentId, null, -1L);
    }

    public void verifyPaymentCaptured(
            String paymentId,
            String expectedOrderId,
            long expectedAmountPaise)
            throws RazorpayException {

        if (circuitBreaker != null && !circuitBreaker.tryAcquirePermission()) {
            throw new RazorpayException(
                    "Payment gateway is temporarily unavailable. Please try again shortly.");
        }
        long start = circuitBreaker == null ? 0L : circuitBreaker.getCurrentTimestamp();
        com.razorpay.Payment payment;
        try {
            payment = getClient().payments.fetch(paymentId);
            if (circuitBreaker != null) {
                circuitBreaker.onResult(
                        circuitBreaker.getCurrentTimestamp() - start,
                        circuitBreaker.getTimestampUnit(),
                        payment);
            }
        } catch (RazorpayException ex) {
            if (circuitBreaker != null) {
                circuitBreaker.onError(
                        circuitBreaker.getCurrentTimestamp() - start,
                        circuitBreaker.getTimestampUnit(),
                        ex);
            }
            throw ex;
        }

        Object rawStatus = payment.get("status");
        String status = rawStatus instanceof String s ? s : null;

        if (!"captured".equalsIgnoreCase(status)) {
            throw new IllegalStateException(
                    "Payment has not been captured. Current status: " + status);
        }

        if (expectedOrderId != null && !expectedOrderId.isBlank()) {
            Object rawOrderId = payment.get("order_id");
            String orderId = rawOrderId instanceof String s ? s : null;
            if (!expectedOrderId.equals(orderId)) {
                throw new IllegalStateException(
                        "Payment does not belong to the expected order");
            }
        }

        Object rawCurrency = payment.get("currency");
        String currency = rawCurrency instanceof String s ? s : null;
        if (currency != null && !"INR".equalsIgnoreCase(currency)) {
            throw new IllegalStateException(
                    "Unexpected payment currency: " + currency);
        }

        if (expectedAmountPaise > 0) {
            Object rawAmount = payment.get("amount");
            long paidAmountPaise = rawAmount instanceof Number number
                    ? number.longValue()
                    : -1L;
            if (paidAmountPaise != expectedAmountPaise) {
                throw new IllegalStateException(
                        "Captured payment amount does not match booking total");
            }
        }
    }

    // Only the public Key ID may be sent to the frontend.
    public String getKeyId() {
        return keyId;
    }
}
