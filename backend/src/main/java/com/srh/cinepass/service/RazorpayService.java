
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

        if (amountInPaise <= 0) {
            throw new IllegalArgumentException(
                    "Payment amount must be greater than zero");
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

        String status = payment.get("status");

        if (!"captured".equalsIgnoreCase(status)) {
            throw new IllegalStateException(
                    "Payment has not been captured. Current status: " + status);
        }
    }

    // Only the public Key ID may be sent to the frontend.
    public String getKeyId() {
        return keyId;
    }
}
