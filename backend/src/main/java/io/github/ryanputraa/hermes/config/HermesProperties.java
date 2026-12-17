package io.github.ryanputraa.hermes.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("hermes")
public record HermesProperties(
        String adminToken,
        @DefaultValue("1MB") DataSize maxBodySize,
        @DefaultValue("168h") Duration retention,
        @DefaultValue Forward forward) {

    /** The body column holds 16 MB, in H2 and in the Postgres schema alike. */
    public static final DataSize MAX_BODY_LIMIT = DataSize.ofMegabytes(16);

    public HermesProperties {
        if (maxBodySize.toBytes() < 1 || maxBodySize.compareTo(MAX_BODY_LIMIT) > 0) {
            throw new IllegalArgumentException("hermes.max-body-size must be between 1B and 16MB, not " + maxBodySize);
        }
        if (retention.isNegative() || retention.isZero()) {
            throw new IllegalArgumentException("hermes.retention must be longer than zero, not " + retention);
        }
    }

    /**
     * How captured requests are passed on to a forward target.
     *
     * @param attempts tries per request, the first one included
     * @param backoff wait before the second try; doubles for each try after it
     * @param timeout connect and response timeout for one try
     */
    public record Forward(
            @DefaultValue("3") int attempts,
            @DefaultValue("2s") Duration backoff,
            @DefaultValue("10s") Duration timeout) {

        public Forward {
            if (attempts < 1 || attempts > 20) {
                throw new IllegalArgumentException("hermes.forward.attempts must be between 1 and 20, not " + attempts);
            }
            if (backoff.isNegative()) {
                throw new IllegalArgumentException("hermes.forward.backoff can't be negative");
            }
            if (timeout.isNegative() || timeout.isZero()) {
                throw new IllegalArgumentException("hermes.forward.timeout must be longer than zero, not " + timeout);
            }
        }
    }
}
