package com.srh.cinepass.dto;

public class GoogleSocialLoginRequest {
    private String credential;
    private String nonce;
    private String redirectUri;

    public String getCredential() { return credential; }
    public void setCredential(String credential) { this.credential = credential; }
    public String getNonce() { return nonce; }
    public void setNonce(String nonce) { this.nonce = nonce; }
    public String getRedirectUri() { return redirectUri; }
    public void setRedirectUri(String redirectUri) { this.redirectUri = redirectUri; }
}
