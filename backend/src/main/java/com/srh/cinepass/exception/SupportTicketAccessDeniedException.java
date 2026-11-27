package com.srh.cinepass.exception;

public class SupportTicketAccessDeniedException extends RuntimeException {

    public SupportTicketAccessDeniedException() {
        super("You do not have access to this support ticket");
    }
}
