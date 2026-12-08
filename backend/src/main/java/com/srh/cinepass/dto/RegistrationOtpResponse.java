package com.srh.cinepass.dto;

public class RegistrationOtpResponse {

    private String message;
    private String email;
    private String challengeId;
    private int expiresInSeconds;
    private int resendAfterSeconds;

    public RegistrationOtpResponse() {
    }

    public RegistrationOtpResponse(
            String message,
            String email,
            String challengeId,
            int expiresInSeconds,
            int resendAfterSeconds) {

        this.message = message;
        this.email = email;
        this.challengeId = challengeId;
        this.expiresInSeconds = expiresInSeconds;
        this.resendAfterSeconds = resendAfterSeconds;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getChallengeId() {
        return challengeId;
    }

    public void setChallengeId(String challengeId) {
        this.challengeId = challengeId;
    }

    public int getExpiresInSeconds() {
        return expiresInSeconds;
    }

    public void setExpiresInSeconds(int expiresInSeconds) {
        this.expiresInSeconds = expiresInSeconds;
    }

    public int getResendAfterSeconds() {
        return resendAfterSeconds;
    }

    public void setResendAfterSeconds(int resendAfterSeconds) {
        this.resendAfterSeconds = resendAfterSeconds;
    }
}
