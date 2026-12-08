package com.srh.cinepass.service;

/**
 * A fully validated registration whose password is already BCrypt-hashed.
 * It exists only between signup validation and OTP confirmation; no user row
 * is created until the code is verified.
 */
public record RegistrationDraft(
        String name,
        String email,
        String role,
        String passwordHash) {
}
