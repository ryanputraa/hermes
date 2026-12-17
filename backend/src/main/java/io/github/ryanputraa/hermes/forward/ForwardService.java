package io.github.ryanputraa.hermes.forward;

import io.github.ryanputraa.hermes.capture.CapturedRequest;
import io.github.ryanputraa.hermes.capture.CapturedRequestRepository;
import io.github.ryanputraa.hermes.config.HermesProperties;
import io.github.ryanputraa.hermes.web.NotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * Sends captured requests on, each on its own virtual thread, with doubling waits between tries.
 *
 * <p>Retries live in memory only. On shutdown, tries already on the wire get to finish, but retries still waiting
 * for their turn are dropped and logged; nothing is resent after a restart.
 */
@Service
public class ForwardService implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ForwardService.class);

    private final Forwarder forwarder;
    private final CapturedRequestRepository requests;
    private final DeliveryRepository deliveries;
    private final HermesProperties properties;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();
    private final CountDownLatch stopping = new CountDownLatch(1);

    public ForwardService(
            Forwarder forwarder,
            CapturedRequestRepository requests,
            DeliveryRepository deliveries,
            HermesProperties properties,
            Clock clock,
            ApplicationEventPublisher events) {
        this.forwarder = forwarder;
        this.requests = requests;
        this.deliveries = deliveries;
        this.properties = properties;
        this.clock = clock;
        this.events = events;
    }

    /**
     * Starts forwarding in the background so the sender gets its answer without waiting on the target. The request
     * counts as in flight from this call until the last try is recorded.
     */
    public void forwardLater(long requestId, String target) {
        if (stopping.getCount() == 0) {
            log.warn("Not forwarding request {}: Hermes is shutting down", requestId);
            return;
        }
        inFlight.add(requestId);
        executor.submit(() -> {
            try {
                deliver(requestId, target, Delivery.Kind.FORWARD, properties.forward().attempts());
            } catch (RuntimeException e) {
                log.warn("Forwarding request {} to {} failed: {}", requestId, target, e.toString());
            } finally {
                inFlight.remove(requestId);
                events.publishEvent(new DeliveryRecorded(requestId));
            }
        });
    }

    /** Records that a request was not forwarded and why, without calling the target. */
    public DeliveryView skip(long requestId, String target, String reason) {
        Forwarder.Attempt none = new Forwarder.Attempt(null, reason, 0, null);
        Delivery saved = deliveries.save(new Delivery(requestId, Delivery.Kind.FORWARD, target, 1, none, clock.instant()));
        return DeliveryView.of(saved);
    }

    /** Whether forwarding of the request is still going on: a try on the wire, or a retry waiting its turn. */
    public boolean inFlight(long requestId) {
        return inFlight.contains(requestId);
    }

    /** Sends a stored request once, now, and returns what happened. */
    public DeliveryView replay(long requestId, String target) {
        List<Delivery> tries = deliver(requestId, target, Delivery.Kind.REPLAY, 1);
        return DeliveryView.of(tries.getLast());
    }

    List<Delivery> deliver(long requestId, String target, Delivery.Kind kind, int attempts) {
        CapturedRequest request =
                requests.findById(requestId).orElseThrow(() -> new NotFoundException("no request with id " + requestId));
        List<Delivery> tries = new ArrayList<>();
        Duration wait = properties.forward().backoff();
        int limit = Math.max(1, attempts);
        for (int attempt = 1; attempt <= limit; attempt++) {
            Forwarder.Attempt result = forwarder.send(request, target);
            tries.add(deliveries.save(new Delivery(requestId, kind, target, attempt, result, clock.instant())));
            events.publishEvent(new DeliveryRecorded(requestId));
            if (result.ok() || !result.retryable() || attempt == limit) {
                break;
            }
            if (!pause(wait)) {
                log.warn("Dropped {} remaining tries for request {}: Hermes is shutting down", limit - attempt, requestId);
                break;
            }
            wait = wait.multipliedBy(2);
        }
        return tries;
    }

    /** Waits between tries; returns false, early, when Hermes is shutting down. */
    private boolean pause(Duration d) {
        if (d.isZero() || d.isNegative()) return stopping.getCount() > 0;
        try {
            return !stopping.await(d.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Wakes retries that are waiting so they give up, and lets tries on the wire finish. Interrupting them instead
     * would also interrupt their database writes, which H2 answers by closing its file.
     */
    @Override
    public void destroy() throws InterruptedException {
        stopping.countDown();
        executor.shutdown();
        long grace = properties.forward().timeout().toMillis() + 2000;
        if (!executor.awaitTermination(grace, TimeUnit.MILLISECONDS)) {
            log.warn("Forwarding didn't finish within {} ms of shutdown; stopping it", grace);
            executor.shutdownNow();
        }
    }
}
