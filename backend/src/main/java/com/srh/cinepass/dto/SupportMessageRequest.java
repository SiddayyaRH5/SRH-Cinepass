package com.srh.cinepass.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class SupportMessageRequest {

    @NotBlank(message = "Message is required")
    @Size(max = 4000, message = "Message must not exceed 4000 characters")
    private String body;

    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }
}
