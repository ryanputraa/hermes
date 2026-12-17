package io.github.ryanputraa.hermes.capture;

import io.github.ryanputraa.hermes.config.HermesProperties;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes requests older than {@code hermes.retention}, every ten minutes. */
@Component
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

    private final CapturedRequestRepository requests;
    private final HermesProperties properties;
    private final Clock clock;

    public RetentionJob(CapturedRequestRepository requests, HermesProperties properties, Clock clock) {
        this.requests = requests;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 600_000, initialDelay = 60_000)
    public int purge() {
        int deleted = requests.deleteOlderThan(clock.instant().minus(properties.retention()));
        if (deleted > 0) {
            log.info("Deleted {} requests older than {}", deleted, properties.retention());
        }
        return deleted;
    }
}
