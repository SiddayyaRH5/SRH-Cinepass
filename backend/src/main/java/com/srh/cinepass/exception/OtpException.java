package com.srh.cinepass.exception;

import org.springframework.http.HttpStatus;

/**
 * A controlled OTP-flow failure. The message is safe to return to the client:
 * it never contains a code, hash, password, SMTP detail or account existence
 * information beyond what the caller already supplied.
 */
public class OtpException extends RuntimeException {

    private final HttpStatus status;

    public OtpException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public static OtpException badRequest(String message) {
        return new OtpException(HttpStatus.BAD_REQUEST, message);
    }

    public static OtpException conflict(String message) {
        return new OtpException(HttpStatus.CONFLICT, message);
    }

    public static OtpException tooManyRequests(String message) {
        return new OtpException(HttpStatus.TOO_MANY_REQUESTS, message);
    }

    public static OtpException serviceUnavailable(String message) {
        return new OtpException(HttpStatus.SERVICE_UNAVAILABLE, message);
    }
}
