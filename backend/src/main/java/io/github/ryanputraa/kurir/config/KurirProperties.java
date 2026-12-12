package io.github.ryanputraa.kurir.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("kurir")
public record KurirProperties(
        String adminToken,
        @DefaultValue("1MB") DataSize maxBodySize,
        @DefaultValue("168h") Duration retention,
        @DefaultValue Forward forward) {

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
            @DefaultValue("10s") Duration timeout) {}
}
