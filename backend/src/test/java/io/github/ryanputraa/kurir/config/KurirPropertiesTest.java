package io.github.ryanputraa.kurir.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ryanputraa.kurir.config.KurirProperties.Forward;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class KurirPropertiesTest {

    private static final Forward FORWARD = new Forward(3, Duration.ofSeconds(2), Duration.ofSeconds(10));

    @Test
    void sensibleSettingsPass() {
        KurirProperties p = new KurirProperties(null, DataSize.ofMegabytes(16), Duration.ofDays(7), FORWARD);
        assertThat(p.maxBodySize()).isEqualTo(KurirProperties.MAX_BODY_LIMIT);
    }

    @Test
    void settingsThatWouldFailLaterAreRefusedAtStartup() {
        assertThatThrownBy(() -> new KurirProperties(null, DataSize.ofMegabytes(17), Duration.ofDays(7), FORWARD))
                .hasMessageContaining("max-body-size");
        assertThatThrownBy(() -> new KurirProperties(null, DataSize.ofBytes(0), Duration.ofDays(7), FORWARD))
                .hasMessageContaining("max-body-size");
        assertThatThrownBy(() -> new KurirProperties(null, DataSize.ofMegabytes(1), Duration.ZERO, FORWARD))
                .hasMessageContaining("retention");
        assertThatThrownBy(() -> new Forward(0, Duration.ZERO, Duration.ofSeconds(1))).hasMessageContaining("attempts");
        assertThatThrownBy(() -> new Forward(1, Duration.ofSeconds(-1), Duration.ofSeconds(1)))
                .hasMessageContaining("backoff");
        assertThatThrownBy(() -> new Forward(1, Duration.ZERO, Duration.ZERO)).hasMessageContaining("timeout");
    }
}
