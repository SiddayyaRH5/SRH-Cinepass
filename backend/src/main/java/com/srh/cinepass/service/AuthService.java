package com.srh.cinepass.service;

import com.srh.cinepass.dto.LoginRequest;
import com.srh.cinepass.dto.LoginResponse;
import com.srh.cinepass.dto.SignupRequest;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.OtpException;
import com.srh.cinepass.repository.UserRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    /**
     * Validates a public signup and hashes its password, but deliberately does
     * not create a user. The caller must confirm the emailed OTP first.
     */
    public RegistrationDraft prepareRegistration(SignupRequest request) {

        if (request.getName() == null ||
            request.getName().isBlank()) {
            throw OtpException.badRequest("Name is required");
        }

        if (request.getEmail() == null ||
            request.getEmail().isBlank()) {
            throw OtpException.badRequest("Email is required");
        }

        if (request.getPassword() == null ||
            request.getPassword().length() < 6) {
            throw OtpException.badRequest(
                "Password must contain at least 6 characters"
            );
        }

        String email = request.getEmail()
                .trim()
                .toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmail(email)) {
            throw OtpException.badRequest(
                "An account with this email already exists"
            );
        }

        /*
         * Public signup can create only USER
         * or THEATRE_OWNER.
         * ADMIN cannot be created from signup.
         */
        String role =
            "THEATRE_OWNER".equalsIgnoreCase(request.getRole())
                ? "THEATRE_OWNER"
                : "USER";

        return new RegistrationDraft(
                request.getName().trim(),
                email,
                role,
                passwordEncoder.encode(request.getPassword())
        );
    }

    /**
     * Creates the user after the registration OTP has been verified. The role
     * is re-normalised here so a tampered pending row can never create an
     * administrator.
     */
    public User createVerifiedUser(RegistrationDraft draft) {

        if (userRepository.existsByEmail(draft.email())) {
            throw OtpException.conflict(
                    "An account with this email already exists");
        }

        String role =
            "THEATRE_OWNER".equals(draft.role())
                ? "THEATRE_OWNER"
                : "USER";

        User user = new User(
                draft.name(),
                draft.email(),
                draft.passwordHash(),
                role
        );

        return userRepository.saveAndFlush(user);
    }

    /**
     * Issues the same 24-hour JWT shape the application has always used, now
     * carrying the user's current session version.
     */
    public LoginResponse issueSession(User user) {

        String token =
            jwtService.generateToken(
                user.getEmail(),
                user.getTokenVersion()
            );

        return new LoginResponse(
            token,
            user.getId(),
            user.getName(),
            user.getEmail(),
            user.getRole()
        );
    }

    public LoginResponse login(LoginRequest request) {

        if (request.getEmail() == null ||
            request.getPassword() == null) {
            throw new RuntimeException(
                "Email and password are required"
            );
        }

        String email = request.getEmail()
                .trim()
                .toLowerCase(Locale.ROOT);

        User user = userRepository
                .findByEmail(email)
                .orElseThrow(() ->
                    new RuntimeException(
                        "Invalid email or password"
                    )
                );

        if (!passwordEncoder.matches(
                request.getPassword(),
                user.getPassword())) {

            throw new RuntimeException(
                "Invalid email or password"
            );
        }

        // A closed account is anonymised, but never authenticate it even if a
        // stale row still matched the submitted identity.
        if (user.getDeletedAt() != null) {
            throw new RuntimeException(
                "Invalid email or password"
            );
        }

        /*
         * Upgrade unprefixed legacy BCrypt hashes (and any explicitly
         * prefixed BCrypt hashes) only after successful password verification.
         * The user's password is never reset and the plaintext is never stored.
         */
        if (passwordEncoder.upgradeEncoding(user.getPassword())) {
            user.setPassword(passwordEncoder.encode(request.getPassword()));
            userRepository.save(user);
        }

        return issueSession(user);
    }
}