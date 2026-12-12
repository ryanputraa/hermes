package io.github.ryanputraa.kurir.capture;

import io.github.ryanputraa.kurir.signature.SignatureStatus;
import java.time.Instant;

/** One line in the request list, and the payload of a live event. */
public record RequestSummary(
        long id,
        long inboxId,
        String method,
        String path,
        String query,
        String contentType,
        long bodySize,
        boolean truncated,
        String remoteAddr,
        Instant receivedAt,
        SignatureStatus signatureStatus) {

    public static RequestSummary of(CapturedRequest r) {
        return new RequestSummary(
                r.getId(),
                r.getInbox().getId(),
                r.getMethod(),
                r.getPath(),
                r.getQuery(),
                r.getContentType(),
                r.getBodySize(),
                r.isTruncated(),
                r.getRemoteAddr(),
                r.getReceivedAt(),
                r.getSignatureStatus());
    }
}
