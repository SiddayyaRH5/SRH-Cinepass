package com.srh.cinepass.exception;

public class SupportTicketNotFoundException extends RuntimeException {

    public SupportTicketNotFoundException() {
        super("Support ticket not found");
    }
}
