package io.github.ryanputraa.hermes.capture;

import io.github.ryanputraa.hermes.forward.DeliveryView;
import io.github.ryanputraa.hermes.signature.SignatureStatus;
import java.time.Instant;
import java.util.List;

public record RequestDetail(
        long id,
        long inboxId,
        String inboxSlug,
        String method,
        String path,
        String query,
        List<Header> headers,
        String contentType,
        Body body,
        long bodySize,
        boolean truncated,
        String remoteAddr,
        Instant receivedAt,
        SignatureStatus signatureStatus,
        String signatureDetail,
        List<DeliveryView> deliveries) {}
