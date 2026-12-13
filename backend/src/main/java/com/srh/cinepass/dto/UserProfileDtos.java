package com.srh.cinepass.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Profile and account-management payloads for the signed-in customer.
 *
 * <p>Only customer-editable fields are accepted. Email, role, verification
 * flags and account status are never bound from a request body.</p>
 */
public final class UserProfileDtos {

    private UserProfileDtos() {
    }

    public record ProfileView(
            Long id,
            String name,
            String email,
            String role,
            String phone,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String postalCode,
            String country) {
    }

    public record ProfileUpdateRequest(
            @NotBlank(message = "Name is required.")
            @Size(max = 80, message = "Name must be at most 80 characters.")
            String name,

            @Size(max = 20, message = "Phone number is too long.")
            String phone,

            @Size(max = 255, message = "Address line 1 is too long.")
            String addressLine1,

            @Size(max = 255, message = "Address line 2 is too long.")
            String addressLine2,

            @Size(max = 100, message = "City is too long.")
            String city,

            @Size(max = 100, message = "State is too long.")
            String state,

            @Size(max = 20, message = "Postal code is too long.")
            String postalCode,

            @Size(max = 100, message = "Country is too long.")
            String country) {
    }

    public record PasswordChangeRequest(
            @NotBlank(message = "Current password is required.")
            String currentPassword,

            @NotBlank(message = "New password is required.")
            @Size(min = 6, max = 72, message = "New password must be between 6 and 72 characters.")
            String newPassword) {
    }

    public record AccountDeletionRequest(
            @NotBlank(message = "Password is required.")
            String password,

            @NotBlank(message = "Type DELETE to confirm.")
            String confirmation) {
    }
}
