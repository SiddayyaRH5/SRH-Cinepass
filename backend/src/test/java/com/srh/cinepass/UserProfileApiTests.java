package com.srh.cinepass;

import com.srh.cinepass.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end contract for the self-service profile endpoints: authentication,
 * ownership, DTO field restrictions, password verification and account closure.
 */
@TestPropertySource(properties = "app.rate-limit.login-per-minute=1000")
class UserProfileApiTests extends com.srh.cinepass.support.TicketTestSupport {

    private static final String PROFILE = "/api/users/me";

    @Test
    void anonymousProfileRequestsAreRejected() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get(PROFILE))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(MockMvcRequestBuilders.put(PROFILE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Anonymous\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(MockMvcRequestBuilders.post(PROFILE + "/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"x\",\"newPassword\":\"yyyyyy\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(MockMvcRequestBuilders.delete(PROFILE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"x\",\"confirmation\":\"DELETE\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerUpdatesOwnProfileAndCannotEscalateRole() throws Exception {
        User customer = createUser("Profile Customer", "USER");

        mockMvc.perform(MockMvcRequestBuilders.get(PROFILE)
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(customer.getEmail()))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.password").doesNotExist());

        mockMvc.perform(MockMvcRequestBuilders.put(PROFILE)
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "  Updated   Name  ",
                                  "phone": "98765 43210",
                                  "addressLine1": "1 Cinema Street",
                                  "addressLine2": "Near the mall",
                                  "city": "Hyderabad",
                                  "state": "Telangana",
                                  "postalCode": "500081",
                                  "country": "India",
                                  "role": "ADMIN",
                                  "email": "attacker@example.test"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated Name"))
                .andExpect(jsonPath("$.phone").value("+919876543210"))
                .andExpect(jsonPath("$.postalCode").value("500081"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.email").value(customer.getEmail()));

        User stored = userRepository.findById(customer.getId()).orElseThrow();
        assertThat(stored.getRole()).isEqualTo("USER");
        assertThat(stored.getEmail()).isEqualTo(customer.getEmail());
        assertThat(stored.getName()).isEqualTo("Updated Name");
        assertThat(stored.getPhone()).isEqualTo("+919876543210");
    }

    @Test
    void invalidProfileInputIsRejected() throws Exception {
        User customer = createUser("Validation Customer", "USER");

        mockMvc.perform(MockMvcRequestBuilders.put(PROFILE)
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"   \"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(MockMvcRequestBuilders.put(PROFILE)
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Valid Name\",\"phone\":\"12345\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(MockMvcRequestBuilders.put(PROFILE)
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Valid Name\",\"postalCode\":\"12\",\"country\":\"India\"}"))
                .andExpect(status().isBadRequest());

        // Nothing was persisted by the rejected requests.
        User stored = userRepository.findById(customer.getId()).orElseThrow();
        assertThat(stored.getName()).isEqualTo("Validation Customer");
    }

    @Test
    void updatingOneProfileNeverTouchesAnotherUser() throws Exception {
        User first = createUser("First Owner", "USER");
        User second = createUser("Second Owner", "USER");

        mockMvc.perform(MockMvcRequestBuilders.put(PROFILE)
                        .header("Authorization", bearer(first))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renamed First\"}"))
                .andExpect(status().isOk());

        User untouched = userRepository.findById(second.getId()).orElseThrow();
        assertThat(untouched.getName()).isEqualTo("Second Owner");
        assertThat(untouched.getPhone()).isNull();
    }

    @Test
    void passwordChangeRequiresTheCurrentPassword() throws Exception {
        User customer = createUser("Password Customer", "USER");

        mockMvc.perform(MockMvcRequestBuilders.post(PROFILE + "/password")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"wrong-password\",\"newPassword\":\"NewPassword123!\"}"))
                .andExpect(status().isBadRequest());

        login(customer.getEmail(), "Password123!")
                .andExpect(status().isOk());
    }

    @Test
    void passwordChangeInvalidatesExistingSessions() throws Exception {
        User customer = createUser("Session Customer", "USER");
        String oldToken = bearer(customer);

        mockMvc.perform(MockMvcRequestBuilders.post(PROFILE + "/password")
                        .header("Authorization", oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Password123!\",\"newPassword\":\"BrandNew123!\"}"))
                .andExpect(status().isOk());

        // The JWT issued before the change is no longer accepted.
        mockMvc.perform(MockMvcRequestBuilders.get(PROFILE)
                        .header("Authorization", oldToken))
                .andExpect(status().isUnauthorized());

        login(customer.getEmail(), "Password123!").andExpect(status().isUnauthorized());
        login(customer.getEmail(), "BrandNew123!").andExpect(status().isOk());
    }

    @Test
    void accountClosureRequiresPasswordAndExplicitConfirmation() throws Exception {
        User customer = createUser("Closure Customer", "USER");

        mockMvc.perform(MockMvcRequestBuilders.delete(PROFILE)
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"Password123!\",\"confirmation\":\"yes\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(MockMvcRequestBuilders.delete(PROFILE)
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"wrong-password\",\"confirmation\":\"DELETE\"}"))
                .andExpect(status().isBadRequest());

        assertThat(userRepository.findById(customer.getId()).orElseThrow().getDeletedAt()).isNull();
    }

    @Test
    void accountClosureAnonymisesTheUserAndRevokesAccess() throws Exception {
        User customer = createUser("Deletion Customer", "USER");
        User other = createUser("Bystander", "USER");
        String oldToken = bearer(customer);
        String originalEmail = customer.getEmail();

        mockMvc.perform(MockMvcRequestBuilders.delete(PROFILE)
                        .header("Authorization", oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"Password123!\",\"confirmation\":\"DELETE\"}"))
                .andExpect(status().isOk());

        User anonymised = userRepository.findById(customer.getId()).orElseThrow();
        assertThat(anonymised.getDeletedAt()).isNotNull();
        assertThat(anonymised.getName()).isEqualTo("Deleted account");
        assertThat(anonymised.getEmail()).startsWith("deleted-").endsWith("@deleted.cinepass.invalid");
        assertThat(anonymised.getEmail()).isNotEqualTo(originalEmail);
        assertThat(anonymised.getPhone()).isNull();

        // The old session and the old credentials stop working.
        mockMvc.perform(MockMvcRequestBuilders.get(PROFILE)
                        .header("Authorization", oldToken))
                .andExpect(status().isUnauthorized());
        login(originalEmail, "Password123!").andExpect(status().isUnauthorized());

        // Another account is untouched.
        assertThat(userRepository.findById(other.getId()).orElseThrow().getDeletedAt()).isNull();
    }

    private org.springframework.test.web.servlet.ResultActions login(String email, String password)
            throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }
}
