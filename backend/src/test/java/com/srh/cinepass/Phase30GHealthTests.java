package com.srh.cinepass;

import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

/** H2-backed health check verification. */
class Phase30GHealthTests extends TicketTestSupport {

    @Test
    void readinessProbeReportsConnectedDatabaseWithOkStatus() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/health/ready"))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.jsonPath("$.status").value("READY"))
                .andExpect(MockMvcResultMatchers.jsonPath("$.database").value("CONNECTED"));
    }

    @Test
    void livenessProbeIsPublic() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/health"))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.jsonPath("$.status").value("UP"))
                .andExpect(MockMvcResultMatchers.jsonPath("$.commit").isString());
    }
}
