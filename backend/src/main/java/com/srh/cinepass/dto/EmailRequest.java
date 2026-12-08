package com.srh.cinepass.dto;

/**
 * Used by resend and forgot-password initiation. Both flows return a generic
 * answer and never reveal whether an account or pending registration exists.
 */
public class EmailRequest {

    private String email;

    public EmailRequest() {
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }
}
