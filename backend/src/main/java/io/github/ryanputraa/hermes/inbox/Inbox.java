package io.github.ryanputraa.hermes.inbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;

@Entity
public class Inbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String slug;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private int responseStatus = 200;

    @Column(nullable = false, length = 200)
    private String responseContentType = "application/json";

    @Column(nullable = false, length = 16384)
    private String responseBody = "{\"ok\":true}";

    @Column(length = 2048)
    private String forwardUrl;

    @Column(nullable = false)
    private boolean forwardEnabled;

    @Column(nullable = false)
    private int maxRequests = 500;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SignatureScheme signatureScheme = SignatureScheme.NONE;

    @Column(length = 512)
    private String signatureSecret;

    @Column(length = 200)
    private String signatureHeader;

    protected Inbox() {}

    public Inbox(String slug, String name, Instant createdAt) {
        this.slug = slug;
        this.name = name;
        this.createdAt = createdAt;
    }

    /** Where forwarding sends requests right now, or null when it's off. */
    public String activeForwardUrl() {
        return forwardEnabled && forwardUrl != null && !forwardUrl.isBlank() ? forwardUrl : null;
    }

    public Long getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public int getResponseStatus() {
        return responseStatus;
    }

    public void setResponseStatus(int responseStatus) {
        this.responseStatus = responseStatus;
    }

    public String getResponseContentType() {
        return responseContentType;
    }

    public void setResponseContentType(String responseContentType) {
        this.responseContentType = responseContentType;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public void setResponseBody(String responseBody) {
        this.responseBody = responseBody;
    }

    public String getForwardUrl() {
        return forwardUrl;
    }

    public void setForwardUrl(String forwardUrl) {
        this.forwardUrl = forwardUrl;
    }

    public boolean isForwardEnabled() {
        return forwardEnabled;
    }

    public void setForwardEnabled(boolean forwardEnabled) {
        this.forwardEnabled = forwardEnabled;
    }

    public int getMaxRequests() {
        return maxRequests;
    }

    public void setMaxRequests(int maxRequests) {
        this.maxRequests = maxRequests;
    }

    public SignatureScheme getSignatureScheme() {
        return signatureScheme;
    }

    public void setSignatureScheme(SignatureScheme signatureScheme) {
        this.signatureScheme = signatureScheme;
    }

    public String getSignatureSecret() {
        return signatureSecret;
    }

    public void setSignatureSecret(String signatureSecret) {
        this.signatureSecret = signatureSecret;
    }

    public String getSignatureHeader() {
        return signatureHeader;
    }

    public void setSignatureHeader(String signatureHeader) {
        this.signatureHeader = signatureHeader;
    }
}
