package com.srh.cinepass.exception;

/** Retryable: a signed refund event arrived before the local refund ID was persisted. */
public class RefundEventNotReadyException extends RuntimeException {
    public RefundEventNotReadyException(String message) {
        super(message);
    }
}
