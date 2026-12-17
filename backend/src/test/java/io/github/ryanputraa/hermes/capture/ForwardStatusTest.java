package io.github.ryanputraa.hermes.capture;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ryanputraa.hermes.forward.Delivery;
import io.github.ryanputraa.hermes.forward.Forwarder;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ForwardStatusTest {

    private static Delivery delivery(int attempt, Integer status, String error) {
        return new Delivery(1, Delivery.Kind.FORWARD, "http://t/", attempt,
                new Forwarder.Attempt(status, error, 5, null), Instant.EPOCH);
    }

    @Test
    void nothingSentAndNothingPendingHasNoStatus() {
        assertThat(ForwardStatus.of(null, false)).isNull();
    }

    @Test
    void theFirstTryOnTheWireIsSending() {
        assertThat(ForwardStatus.of(null, true)).isEqualTo(new ForwardStatus("sending", null, 0, null, null));
    }

    @Test
    void aFailedTryWithRetriesLeftIsStillSending() {
        assertThat(ForwardStatus.of(delivery(1, 503, null), true).state()).isEqualTo("sending");
        assertThat(ForwardStatus.of(delivery(3, 503, null), false).state()).isEqualTo("failed");
        assertThat(ForwardStatus.of(delivery(3, null, "connection refused"), false).error()).isEqualTo("connection refused");
    }

    @Test
    void aSuccessIsFinalEvenBeforeTheRunIsMarkedDone() {
        // The update event for a try is sent while the run is still marked in flight.
        ForwardStatus status = ForwardStatus.of(delivery(1, 200, null), true);
        assertThat(status.state()).isEqualTo("ok");
        assertThat(status.statusCode()).isEqualTo(200);
        assertThat(status.tries()).isEqualTo(1);
    }
}
