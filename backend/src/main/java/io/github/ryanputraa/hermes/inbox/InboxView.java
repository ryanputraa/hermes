package io.github.ryanputraa.hermes.inbox;

import java.time.Instant;

/** What the API shows of an inbox. The signing secret is never sent back, only whether one is set. */
public record InboxView(
        long id,
        String slug,
        String name,
        Instant createdAt,
        int responseStatus,
        String responseContentType,
        String responseBody,
        String forwardUrl,
        boolean forwardEnabled,
        int maxRequests,
        SignatureScheme signatureScheme,
        boolean signatureSecretSet,
        String signatureHeader,
        long requestCount) {

    public static InboxView of(Inbox i, long requestCount) {
        return new InboxView(
                i.getId(),
                i.getSlug(),
                i.getName(),
                i.getCreatedAt(),
                i.getResponseStatus(),
                i.getResponseContentType(),
                i.getResponseBody(),
                i.getForwardUrl(),
                i.isForwardEnabled(),
                i.getMaxRequests(),
                i.getSignatureScheme(),
                i.getSignatureSecret() != null && !i.getSignatureSecret().isEmpty(),
                i.getSignatureHeader(),
                requestCount);
    }
}
