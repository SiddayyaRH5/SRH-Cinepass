package com.srh.cinepass;

import com.srh.cinepass.entity.User;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Administrator-only staged snapshot backfill API.
 *
 * <p>The endpoints stay inside the ADMIN-protected {@code /api/admin/**} area.
 * The execution endpoint requires an explicit operator confirmation and never
 * deletes anything.</p>
 */
class RetentionBackfillApiTests extends TicketTestSupport {

    @BeforeEach
    void setUp() {
        testClock.set(LocalDateTime.of(2026, 12, 1, 12, 0));
    }

    @Test
    void backfillEndpointsRequireAuthentication() throws Exception {

        mockMvc.perform(get("/api/admin/retention/backfill/status"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/retention/backfill/preview"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/admin/retention/backfill/execute"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/retention/backfill/runs"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void backfillEndpointsRequireTheAdminRole() throws Exception {

        User customer = createUser("Backfill Customer", "USER");

        mockMvc.perform(get("/api/admin/retention/backfill/status")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/retention/backfill/preview")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/retention/backfill/runs")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/retention/backfill/execute")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirm\":true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void executeRequiresExplicitConfirmation() throws Exception {

        User admin = createUser("Backfill Admin", "ADMIN");

        mockMvc.perform(post("/api/admin/retention/backfill/execute")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/admin/retention/backfill/execute")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirm\":false}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anAdminCanPreviewStatusAndExecuteTheBackfill() throws Exception {

        User admin = createUser("Backfill Admin", "ADMIN");

        mockMvc.perform(get("/api/admin/retention/backfill/preview")
                        .param("limit", "10")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/retention/backfill/status")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        mockMvc.perform(post("/api/admin/retention/backfill/execute")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirm\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executed").value(false))
                .andExpect(jsonPath("$.status").value("SKIPPED"));

        mockMvc.perform(get("/api/admin/retention/backfill/runs")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void theBackfillStatusExposesPendingCandidates() throws Exception {

        User admin = createUser("Backfill Admin", "ADMIN");

        mockMvc.perform(get("/api/admin/retention/backfill/status")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.retentionDays").value(7))
                .andExpect(jsonPath("$.movieRetentionDays").value(30));
    }
}
