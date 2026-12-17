package io.github.ryanputraa.hermes.forward;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ryanputraa.hermes.capture.CapturedRequest;
import io.github.ryanputraa.hermes.capture.Header;
import io.github.ryanputraa.hermes.capture.HeaderCodec;
import io.github.ryanputraa.hermes.config.HermesProperties;
import io.github.ryanputraa.hermes.support.FakeTarget;
import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class ForwarderTest {

    private static final Duration TIMEOUT = Duration.ofMillis(800);

    private final Forwarder forwarder = new Forwarder(new HermesProperties(
            "t", DataSize.ofKilobytes(1), Duration.ofHours(1), new HermesProperties.Forward(1, Duration.ZERO, TIMEOUT)));

    private static CapturedRequest request(List<Header> headers, String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return new CapturedRequest(null, "POST", "", null, HeaderCodec.write(headers), "text/plain", bytes,
                bytes.length, false, "127.0.0.1", Instant.EPOCH);
    }

    /** A one-connection server that reads the request head and then lets {@code reply} write whatever it likes. */
    private static ServerSocket rawServer(Consumer<OutputStream> reply) throws IOException {
        ServerSocket server = new ServerSocket(0);
        Thread.ofVirtual().start(() -> {
            try (Socket socket = server.accept()) {
                var in = socket.getInputStream();
                // Skip to the end of the headers; the body is short and arrives with them.
                byte[] buf = new byte[8192];
                in.read(buf);
                reply.accept(socket.getOutputStream());
            } catch (IOException ignored) {
                // The client hung up, which is what some tests want.
            }
        });
        return server;
    }

    @Test
    void aTargetThatDribblesItsBodyIsCutOffAtTheTimeout() throws Exception {
        try (ServerSocket server = rawServer(out -> {
            try {
                out.write("HTTP/1.1 200 OK\r\nContent-Length: 100000\r\n\r\n".getBytes());
                out.flush();
                for (int i = 0; i < 100; i++) {
                    out.write('x');
                    out.flush();
                    Thread.sleep(200);
                }
            } catch (IOException | InterruptedException ignored) {
                // Expected once the client gives up.
            }
        })) {
            long start = System.nanoTime();
            Forwarder.Attempt a = forwarder.send(request(List.of(), "hi"), "http://127.0.0.1:" + server.getLocalPort() + "/");
            long took = Duration.ofNanos(System.nanoTime() - start).toMillis();
            assertThat(a.statusCode()).isNull();
            assertThat(a.error()).startsWith("timed out");
            assertThat(a.retryable()).isTrue();
            assertThat(took).isLessThan(TIMEOUT.toMillis() + 1500);
        }
    }

    @Test
    void onlyTheStartOfABigAnswerIsRead() throws Exception {
        try (ServerSocket server = rawServer(out -> {
            try {
                // Claims 50 MB and sends it as fast as it can; Hermes should take 8 KB and hang up.
                out.write("HTTP/1.1 201 Created\r\nContent-Length: 52428800\r\n\r\n".getBytes());
                byte[] chunk = "y".repeat(65536).getBytes();
                for (int i = 0; i < 800; i++) out.write(chunk);
            } catch (IOException ignored) {
                // Expected once the client stops reading.
            }
        })) {
            Forwarder.Attempt a = forwarder.send(request(List.of(), "hi"), "http://127.0.0.1:" + server.getLocalPort() + "/");
            assertThat(a.statusCode()).isEqualTo(201);
            assertThat(a.snippet()).hasSize(Forwarder.SNIPPET_LIMIT);
        }
    }

    @Test
    void countsHopsAndDoesNotDuplicateHermesHeaders() throws Exception {
        try (FakeTarget target = new FakeTarget()) {
            List<Header> headers = List.of(
                    new Header("X-Hermes-Hops", "2"),
                    new Header("X-Hermes-Request-Id", "77"),
                    new Header("Connection", "keep-alive"),
                    new Header("X-Custom", "kept"));
            forwarder.send(request(headers, "hi"), target.url("/in"));
            FakeTarget.Received got = target.received.getFirst();
            assertThat(got.headers().get("X-hermes-hops")).containsExactly("3");
            assertThat(got.headers().get("X-hermes-request-id")).containsExactly("null");
            assertThat(got.header("X-Custom")).isEqualTo("kept");
        }
    }

    @Test
    void hopCountReadsJunkAsZero() {
        assertThat(Forwarder.hops(List.of())).isZero();
        assertThat(Forwarder.hops(List.of(new Header("x-hermes-hops", " 4 ")))).isEqualTo(4);
        assertThat(Forwarder.hops(List.of(new Header("X-Hermes-Hops", "lots")))).isZero();
        assertThat(Forwarder.hops(List.of(new Header("X-Hermes-Hops", "-3")))).isZero();
    }

    @Test
    void badUrlsAndRefusedConnectionsAreReportedNotThrown() throws Exception {
        assertThat(forwarder.send(request(List.of(), ""), "http://exa mple.com/").error()).startsWith("bad target URL");
        int closed;
        try (ServerSocket s = new ServerSocket(0)) {
            closed = s.getLocalPort();
        }
        Forwarder.Attempt a = forwarder.send(request(List.of(), ""), "http://127.0.0.1:" + closed + "/");
        assertThat(a.statusCode()).isNull();
        assertThat(a.error()).isNotBlank();
    }
}
