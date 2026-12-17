package io.github.ryanputraa.hermes.forward;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.ryanputraa.hermes.capture.CapturedRequest;
import io.github.ryanputraa.hermes.capture.CapturedRequestRepository;
import io.github.ryanputraa.hermes.config.HermesProperties;
import io.github.ryanputraa.hermes.support.Wait;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class ForwardServiceTest {

    @Test
    void shutdownDropsWaitingRetriesQuicklyWithoutInterruptingThem() throws Exception {
        Forwarder forwarder = mock(Forwarder.class);
        when(forwarder.send(any(), anyString())).thenReturn(new Forwarder.Attempt(503, null, 1, null));
        CapturedRequestRepository requests = mock(CapturedRequestRepository.class);
        when(requests.findById(anyLong())).thenReturn(Optional.of(mock(CapturedRequest.class)));
        DeliveryRepository deliveries = mock(DeliveryRepository.class);
        List<Boolean> interruptedWhileSaving = new CopyOnWriteArrayList<>();
        when(deliveries.save(any())).thenAnswer(call -> {
            interruptedWhileSaving.add(Thread.currentThread().isInterrupted());
            return call.getArgument(0);
        });
        List<Object> events = new CopyOnWriteArrayList<>();
        HermesProperties properties = new HermesProperties("t", DataSize.ofKilobytes(1), Duration.ofHours(1),
                new HermesProperties.Forward(5, Duration.ofSeconds(30), Duration.ofSeconds(1)));
        ForwardService service = new ForwardService(forwarder, requests, deliveries, properties,
                Clock.fixed(Instant.EPOCH, java.time.ZoneOffset.UTC), events::add);

        service.forwardLater(7, "http://target/");
        assertThat(service.inFlight(7)).isTrue();
        Wait.until(() -> interruptedWhileSaving.size() == 1);

        long start = System.nanoTime();
        service.destroy();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));

        assertThat(interruptedWhileSaving).containsExactly(false);
        assertThat(service.inFlight(7)).isFalse();
        // One event for the try, one when forwarding of the request is over.
        assertThat(events).containsExactly(new DeliveryRecorded(7), new DeliveryRecorded(7));

        service.forwardLater(8, "http://target/");
        assertThat(service.inFlight(8)).isFalse();
    }
}
