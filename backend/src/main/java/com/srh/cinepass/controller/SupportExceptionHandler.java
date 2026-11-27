package com.srh.cinepass.controller;

import com.srh.cinepass.exception.RateLimitExceededException;
import com.srh.cinepass.exception.SupportTicketAccessDeniedException;
import com.srh.cinepass.exception.SupportTicketNotFoundException;
import com.srh.cinepass.exception.SupportTicketOperationException;
import com.srh.cinepass.service.AiProviderUnavailableException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * Narrow, safe error responses for the customer support and admin support
 * controllers. Existing controllers keep their current error handling.
 */
@RestControllerAdvice(assignableTypes = {
        SupportController.class,
        AdminSupportController.class,
        SupportNotificationController.class,
        AiChatController.class})
public class SupportExceptionHandler {

    @ExceptionHandler(SupportTicketNotFoundException.class)
    public ResponseEntity<Map<String, String>> notFound(SupportTicketNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(SupportTicketAccessDeniedException.class)
    public ResponseEntity<Map<String, String>> denied(SupportTicketAccessDeniedException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(SupportTicketOperationException.class)
    public ResponseEntity<Map<String, String>> ticketOperation(SupportTicketOperationException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<Map<String, String>> rateLimited(RateLimitExceededException exception) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(AiProviderUnavailableException.class)
    public ResponseEntity<Map<String, String>> aiUnavailable(AiProviderUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> validation(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .orElse("The request is invalid");

        return ResponseEntity.badRequest().body(Map.of("message", message));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> unreadable(HttpMessageNotReadableException exception) {
        return ResponseEntity.badRequest().body(Map.of("message", "Malformed request body"));
    }
}
