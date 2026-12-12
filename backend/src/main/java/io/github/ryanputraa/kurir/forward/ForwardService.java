package io.github.ryanputraa.kurir.forward;

import io.github.ryanputraa.kurir.capture.CapturedRequest;
import io.github.ryanputraa.kurir.capture.CapturedRequestRepository;
import io.github.ryanputraa.kurir.config.KurirProperties;
import io.github.ryanputraa.kurir.web.NotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Service;

@Service
public class ForwardService implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ForwardService.class);

    private final Forwarder forwarder;
    private final CapturedRequestRepository requests;
    private final DeliveryRepository deliveries;
    private final KurirProperties properties;
    private final Clock clock;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public ForwardService(
            Forwarder forwarder,
            CapturedRequestRepository requests,
            DeliveryRepository deliveries,
            KurirProperties properties,
            Clock clock) {
        this.forwarder = forwarder;
        this.requests = requests;
        this.deliveries = deliveries;
        this.properties = properties;
        this.clock = clock;
    }

    /** Starts forwarding in the background so the sender gets its answer without waiting on the target. */
    public void forwardLater(long requestId, String target) {
        executor.submit(() -> {
            try {
                deliver(requestId, target, Delivery.Kind.FORWARD, properties.forward().attempts());
            } catch (RuntimeException e) {
                log.warn("Forwarding request {} to {} failed: {}", requestId, target, e.toString());
            }
        });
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
        for (int attempt = 1; attempt <= Math.max(1, attempts); attempt++) {
            Forwarder.Attempt result = forwarder.send(request, target);
            tries.add(deliveries.save(new Delivery(requestId, kind, target, attempt, result, clock.instant())));
            if (result.ok() || !result.retryable() || attempt == attempts) {
                break;
            }
            if (!sleep(wait)) {
                break;
            }
            wait = wait.multipliedBy(2);
        }
        return tries;
    }

    private static boolean sleep(Duration d) {
        if (d.isZero() || d.isNegative()) return true;
        try {
            Thread.sleep(d);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
    }
}
