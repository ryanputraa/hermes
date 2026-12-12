package io.github.ryanputraa.kurir.forward;

import io.github.ryanputraa.kurir.capture.CapturedRequest;
import io.github.ryanputraa.kurir.capture.Header;
import io.github.ryanputraa.kurir.capture.HeaderCodec;
import io.github.ryanputraa.kurir.config.KurirProperties;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Sends one captured request to one URL, once. Retries are {@link ForwardService}'s job. */
@Component
public class Forwarder {

    /** Hop-by-hop headers, and the ones the JDK client sets itself and refuses to take from us. */
    static final Set<String> SKIPPED_HEADERS = Set.of(
            "connection",
            "keep-alive",
            "proxy-authenticate",
            "proxy-authorization",
            "proxy-connection",
            "te",
            "trailer",
            "transfer-encoding",
            "upgrade",
            "host",
            "content-length",
            "expect",
            "http2-settings");

    private static final int SNIPPET_LIMIT = 2000;

    public record Attempt(Integer statusCode, String error, long durationMs, String snippet) {

        public boolean ok() {
            return statusCode != null && statusCode >= 200 && statusCode < 300;
        }

        /** Network errors, timeouts, 408, 429 and 5xx are worth another try; other answers won't change. */
        public boolean retryable() {
            return statusCode == null || statusCode == 408 || statusCode == 429 || statusCode >= 500;
        }
    }

    private final HttpClient client;
    private final KurirProperties properties;

    public Forwarder(KurirProperties properties) {
        this.properties = properties;
        this.client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(properties.forward().timeout())
                .build();
    }

    public Attempt send(CapturedRequest request, String url) {
        long start = System.nanoTime();
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(properties.forward().timeout());
            for (Header h : HeaderCodec.read(request.getHeaders())) {
                if (SKIPPED_HEADERS.contains(h.name().toLowerCase(Locale.ROOT))) continue;
                try {
                    builder.header(h.name(), h.value());
                } catch (IllegalArgumentException e) {
                    // The JDK refuses a few more names and odd values; the target can live without them.
                }
            }
            builder.header("X-Kurir-Request-Id", String.valueOf(request.getId()));
            byte[] body = request.getBody();
            builder.method(
                    request.getMethod(),
                    body.length == 0 ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
            HttpResponse<byte[]> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            return new Attempt(response.statusCode(), null, millisSince(start), snippet(response.body()));
        } catch (HttpTimeoutException e) {
            return new Attempt(null, "timed out after " + properties.forward().timeout().toMillis() + " ms", millisSince(start), null);
        } catch (IOException e) {
            return new Attempt(null, describe(e), millisSince(start), null);
        } catch (IllegalArgumentException e) {
            return new Attempt(null, "bad target URL: " + e.getMessage(), millisSince(start), null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Attempt(null, "interrupted", millisSince(start), null);
        }
    }

    private static String describe(IOException e) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            message = e.getClass().getSimpleName();
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }

    private static String snippet(byte[] body) {
        if (body == null || body.length == 0) return null;
        String text = new String(body, 0, Math.min(body.length, SNIPPET_LIMIT * 4), StandardCharsets.UTF_8);
        return text.length() > SNIPPET_LIMIT ? text.substring(0, SNIPPET_LIMIT) : text;
    }

    private static long millisSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
