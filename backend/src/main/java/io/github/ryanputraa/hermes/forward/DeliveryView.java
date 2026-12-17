package io.github.ryanputraa.hermes.forward;

import java.time.Instant;

public record DeliveryView(
        long id,
        long requestId,
        Delivery.Kind kind,
        String target,
        int attempt,
        Integer statusCode,
        String error,
        long durationMs,
        String responseSnippet,
        Instant deliveredAt,
        boolean ok) {

    public static DeliveryView of(Delivery d) {
        return new DeliveryView(
                d.getId(),
                d.getRequestId(),
                d.getKind(),
                d.getTarget(),
                d.getAttempt(),
                d.getStatusCode(),
                d.getError(),
                d.getDurationMs(),
                d.getResponseSnippet(),
                d.getDeliveredAt(),
                d.succeeded());
    }
}
