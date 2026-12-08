package com.srh.cinepass.service;

/**
 * Delivery seam for OTP emails. Tests replace this bean with a mock so no
 * real message can leave the process.
 */
public interface OtpMailSender {

    void send(OtpMailMessage message);
}
