package com.srh.cinepass;

import com.srh.cinepass.dto.SupportMessageView;
import com.srh.cinepass.dto.SupportTicketView;
import com.srh.cinepass.entity.SupportStatus;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SupportApiTests extends TicketTestSupport {

    @Autowired
    private com.srh.cinepass.service.SupportTicketService supportTicketService;

    @Autowired
    private com.srh.cinepass.repository.SupportMessageRepository supportMessageRepository;

    @Autowired
    private com.srh.cinepass.repository.SupportNotificationRepository supportNotificationRepository;

    private String createBody(String subject, String category, String priority) {
        return String.format(
                "{\"subject\":\"%s\",\"description\":\"Detailed issue description\","
                        + "\"category\":\"%s\",\"priority\":\"%s\"}",
                subject, category, priority);
    }

    @Test
    void supportEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/support/tickets")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/support/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("Test", "OTHER", "LOW")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/ai/conversations")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Hello\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerCanCreateTicketWithUniqueReferenceAndOpeningMessage() throws Exception {
        User customer = createUser("Support Customer", "USER");

        mockMvc.perform(post("/api/support/tickets")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("Broken seats", "BOOKING", "HIGH")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketReference").value(
                        org.hamcrest.Matchers.startsWith("SUP-")))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.priority").value("HIGH"));

        SupportTicketView view = supportTicketService.listTickets(customer.getId()).get(0);

        mockMvc.perform(get("/api/support/tickets/" + view.ticketId() + "/messages")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].authorRole").value("CUSTOMER"));
    }

    @Test
    void customerSeesOnlyOwnTicketsAndCannotReadAnotherCustomersTicket() throws Exception {
        User owner = createUser("Ticket Owner", "USER");
        User other = createUser("Other Customer", "USER");

        SupportTicketView own = supportTicketService.createTicket(owner.getId(),
                new com.srh.cinepass.dto.SupportTicketCreateRequest() {{
                    setSubject("Own issue");
                    setDescription("Own issue detail");
                    setCategory(com.srh.cinepass.entity.SupportCategory.ACCOUNT);
                    setPriority(com.srh.cinepass.entity.SupportPriority.LOW);
                }}, null);

        supportTicketService.createTicket(other.getId(),
                new com.srh.cinepass.dto.SupportTicketCreateRequest() {{
                    setSubject("Other issue");
                    setDescription("Other issue detail");
                    setCategory(com.srh.cinepass.entity.SupportCategory.OTHER);
                }}, null);

        mockMvc.perform(get("/api/support/tickets").header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].ticketId").value(own.ticketId()));

        mockMvc.perform(get("/api/support/tickets/" + own.ticketId())
                        .header("Authorization", bearer(other)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/support/tickets/" + own.ticketId() + "/messages")
                        .header("Authorization", bearer(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"I should not be able to reply\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanManageStatusPriorityAndReplyWithoutLeakingNotesToCustomer() throws Exception {
        User customer = createUser("Managed Customer", "USER");
        User admin = createUser("Support Admin", "ADMIN");

        SupportTicketView ticket = supportTicketService.createTicket(customer.getId(),
                new com.srh.cinepass.dto.SupportTicketCreateRequest() {{
                    setSubject("Payment failure");
                    setDescription("Payment failed but amount was debited");
                    setCategory(com.srh.cinepass.entity.SupportCategory.PAYMENT);
                }}, null);

        mockMvc.perform(patch("/api/admin/support/tickets/" + ticket.ticketId() + "/status")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));

        SupportMessageView note = supportTicketService.addCustomerMessage(ticket.ticketId(), customer.getId(),
                new com.srh.cinepass.dto.SupportMessageRequest() {{
                    setBody("Still not working");
                }});
        assertThat(note).isNotNull();

        // Customer replying to a resolved ticket reopens it.
        SupportTicketView reopened = supportTicketService.getTicket(ticket.ticketId(), customer.getId());
        assertThat(reopened.status()).isEqualTo("OPEN");

        mockMvc.perform(post("/api/admin/support/tickets/" + ticket.ticketId() + "/notes")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"Internal fraud review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.internalNote").value(true));

        mockMvc.perform(get("/api/support/tickets/" + ticket.ticketId() + "/messages")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.internalNote == true)]").doesNotExist());

        mockMvc.perform(get("/api/admin/support/tickets/" + ticket.ticketId() + "/messages")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.internalNote == true)]").exists());
    }

    @Test
    void chatHandoffMarksTicketAsEscalated() throws Exception {
        User customer = createUser("Handoff Customer", "USER");

        mockMvc.perform(post("/api/support/tickets/handoff")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"AI handoff\",\"description\":\"Need a human\","
                                + "\"category\":\"OTHER\",\"priority\":\"MEDIUM\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("CHATBOT"))
                .andExpect(jsonPath("$.ticketReference").value(
                        org.hamcrest.Matchers.startsWith("SUP-")));
    }

    @Test
    void ordinaryCustomerCannotAccessAdminSupportEndpoints() throws Exception {
        User customer = createUser("Plain Customer", "USER");

        mockMvc.perform(get("/api/admin/support/tickets").header("Authorization", bearer(customer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void reassignmentAndNotificationsAreRecorded() throws Exception {
        User customer = createUser("Notify Customer", "USER");
        User admin = createUser("Notify Admin", "ADMIN");
        User staff = createUser("Assign Staff", "STAFF");

        SupportTicketView ticket = supportTicketService.createTicket(customer.getId(),
                new com.srh.cinepass.dto.SupportTicketCreateRequest() {{
                    setSubject("QR problem");
                    setDescription("QR will not scan");
                    setCategory(com.srh.cinepass.entity.SupportCategory.QR);
                }}, null);

        mockMvc.perform(post("/api/admin/support/tickets/" + ticket.ticketId() + "/assign")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":" + staff.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedToUserId").value(staff.getId()));

        mockMvc.perform(patch("/api/admin/support/tickets/" + ticket.ticketId() + "/status")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/support/notifications").header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].notificationType").value("STATUS_CHANGE"));
    }

    @Test
    void customerCanReopenResolvedTicketExplicitly() throws Exception {
        User customer = createUser("Reopen Customer", "USER");
        User admin = createUser("Reopen Admin", "ADMIN");

        SupportTicketView ticket = supportTicketService.createTicket(customer.getId(),
                new com.srh.cinepass.dto.SupportTicketCreateRequest() {{
                    setSubject("Reopen me");
                    setDescription("Please reopen");
                }}, null);

        mockMvc.perform(patch("/api/admin/support/tickets/" + ticket.ticketId() + "/status")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));

        mockMvc.perform(post("/api/support/tickets/" + ticket.ticketId() + "/reopen")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));

        mockMvc.perform(post("/api/support/tickets/" + ticket.ticketId() + "/reopen")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isConflict());
    }
}
