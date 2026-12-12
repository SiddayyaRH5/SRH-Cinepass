package com.srh.cinepass.service;

import com.srh.cinepass.dto.UserProfileDtos.AccountDeletionRequest;
import com.srh.cinepass.dto.UserProfileDtos.PasswordChangeRequest;
import com.srh.cinepass.dto.UserProfileDtos.ProfileUpdateRequest;
import com.srh.cinepass.dto.UserProfileDtos.ProfileView;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Self-service profile and account lifecycle for the signed-in customer.
 *
 * <p>The account is always resolved from the authenticated principal's id and
 * reloaded inside the transaction - a request body can never select another
 * user. Email, role, verification flags and account status are not updatable
 * here.</p>
 */
@Service
public class UserProfileService {

    private static final Pattern INDIAN_MOBILE = Pattern.compile("^(?:\\+91)?[6-9]\\d{9}$");
    private static final Pattern INDIAN_PIN = Pattern.compile("^[1-9][0-9]{5}$");
    private static final Pattern GENERIC_PIN = Pattern.compile("^[A-Za-z0-9 -]{3,10}$");
    private static final int NAME_MIN = 2;
    private static final int NAME_MAX = 80;
    private static final int PASSWORD_MIN = 6;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public UserProfileService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ProfileView profile(User principal) {
        return view(requireAccount(principal));
    }

    @Transactional
    public ProfileView updateProfile(User principal, ProfileUpdateRequest request) {
        User user = requireAccount(principal);

        String country = trimToNull(request.country());

        user.setName(normalizeName(request.name()));
        user.setPhone(normalizePhone(request.phone()));
        user.setAddressLine1(trimToNull(request.addressLine1()));
        user.setAddressLine2(trimToNull(request.addressLine2()));
        user.setCity(trimToNull(request.city()));
        user.setState(trimToNull(request.state()));
        user.setPostalCode(normalizePostalCode(request.postalCode(), country));
        user.setCountry(country);

        return view(userRepository.saveAndFlush(user));
    }

    @Transactional
    public void changePassword(User principal, PasswordChangeRequest request) {
        User user = requireAccount(principal);

        if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            throw badRequest("Current password is incorrect.");
        }
        if (request.newPassword().equals(request.currentPassword())) {
            throw badRequest("Choose a password different from the current one.");
        }
        if (request.newPassword().trim().length() < PASSWORD_MIN) {
            throw badRequest("New password must be at least " + PASSWORD_MIN + " characters.");
        }

        user.setPassword(passwordEncoder.encode(request.newPassword()));
        // Invalidates every JWT issued before this change.
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);
    }

    /**
     * Closes the account by anonymising and disabling the user row.
     *
     * <p>Bookings, payments, tickets, reviews, rewards and audit records are
     * retained for financial and legal reasons, so the row is never physically
     * deleted. The stored password becomes an unguessable hash, the email is
     * replaced, personal details are cleared and the token version is bumped so
     * every existing session stops working.</p>
     */
    @Transactional
    public void deleteAccount(User principal, AccountDeletionRequest request) {
        User user = requireAccount(principal);

        if (!"DELETE".equalsIgnoreCase(request.confirmation() == null ? "" : request.confirmation().trim())) {
            throw badRequest("Type DELETE to confirm account closure.");
        }
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw badRequest("Password is incorrect.");
        }

        user.setEmail("deleted-" + user.getId() + "-"
                + UUID.randomUUID().toString().substring(0, 8)
                + "@deleted.cinepass.invalid");
        user.setName("Deleted account");
        user.setPhone(null);
        user.setAddressLine1(null);
        user.setAddressLine2(null);
        user.setCity(null);
        user.setState(null);
        user.setPostalCode(null);
        user.setCountry(null);
        user.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setTokenVersion(user.getTokenVersion() + 1);
        user.setDeletedAt(LocalDateTime.now(clock));

        userRepository.save(user);
    }

    private User requireAccount(User principal) {
        if (principal == null || principal.getId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required.");
        }
        User user = userRepository.findById(principal.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Authentication is required."));
        if (user.getDeletedAt() != null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required.");
        }
        return user;
    }

    private ProfileView view(User user) {
        return new ProfileView(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getPhone(),
                user.getAddressLine1(),
                user.getAddressLine2(),
                user.getCity(),
                user.getState(),
                user.getPostalCode(),
                user.getCountry());
    }

    private String normalizeName(String value) {
        String name = value == null ? "" : value.trim().replaceAll("\\s+", " ");
        boolean hasLetter = name.chars().anyMatch(Character::isLetter);
        boolean valid = name.length() >= NAME_MIN
                && name.length() <= NAME_MAX
                && hasLetter
                && name.chars().noneMatch(Character::isISOControl);
        if (!valid) {
            throw badRequest("Enter a valid name (2-80 characters).");
        }
        return name;
    }

    private String normalizePhone(String value) {
        String raw = trimToNull(value);
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("[\\s().-]", "");
        if (!INDIAN_MOBILE.matcher(digits).matches()) {
            throw badRequest("Enter a valid Indian mobile number.");
        }
        String national = digits.substring(digits.length() - 10);
        return "+91" + national;
    }

    private String normalizePostalCode(String value, String country) {
        String code = trimToNull(value);
        if (code == null) {
            return null;
        }
        boolean india = country == null
                || "india".equals(country.toLowerCase(Locale.ROOT))
                || "in".equalsIgnoreCase(country);
        if (india) {
            if (!INDIAN_PIN.matcher(code).matches()) {
                throw badRequest("Enter a valid 6-digit PIN code.");
            }
        } else if (!GENERIC_PIN.matcher(code).matches()) {
            throw badRequest("Enter a valid postal code.");
        }
        return code;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
