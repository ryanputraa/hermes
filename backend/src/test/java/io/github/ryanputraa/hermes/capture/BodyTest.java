package io.github.ryanputraa.hermes.capture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class BodyTest {

    @Test
    void utf8StaysText() {
        assertThat(Body.of("halo dunia ✓".getBytes(StandardCharsets.UTF_8))).isEqualTo(new Body("utf8", "halo dunia ✓"));
    }

    @Test
    void binaryBecomesBase64() {
        Body b = Body.of(new byte[] {(byte) 0xff, 0x00, (byte) 0xfe});
        assertThat(b.encoding()).isEqualTo("base64");
        assertThat(b.content()).isEqualTo("/wD+");
    }

    @Test
    void copyStopsStoringAtTheLimitButCountsEverything() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        long total = CaptureService.copy(new ByteArrayInputStream(new byte[20_000]), out, 10_000);
        assertThat(total).isEqualTo(20_000);
        assertThat(out.size()).isEqualTo(10_000);
    }

    @Test
    void headerLookupIgnoresCase() {
        List<Header> headers = List.of(new Header("X-One", "1"), new Header("x-one", "2"));
        assertThat(HeaderCodec.first(headers, "x-ONE")).isEqualTo("1");
        assertThat(HeaderCodec.first(headers, "x-two")).isNull();
        assertThat(HeaderCodec.read(HeaderCodec.write(headers))).isEqualTo(headers);
    }
}
