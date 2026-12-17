package io.github.ryanputraa.hermes.forward;

import io.github.ryanputraa.hermes.capture.CapturedRequest;
import io.github.ryanputraa.hermes.capture.Header;
import io.github.ryanputraa.hermes.capture.HeaderCodec;
import io.github.ryanputraa.hermes.config.HermesProperties;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.stereotype.Component;

/** Sends one captured request to one URL, once. Retries are {@link ForwardService}'s job. */
@Component
public class Forwarder {

    /** Added to every request Hermes sends, so the target can find the capture it came from. */
    public static final String REQUEST_ID_HEADER = "X-Hermes-Request-Id";

    /**
     * How many Hermes inboxes a request has already passed through. An inbox that forwards to itself, or two that
     * forward to each other, would otherwise go round for ever.
     */
    public static final String HOPS_HEADER = "X-Hermes-Hops";

    /** Hop-by-hop headers, the ones the JDK client sets itself and refuses to take from us, and Hermes's own. */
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
            "http2-settings",
            REQUEST_ID_HEADER.toLowerCase(Locale.ROOT),
            HOPS_HEADER.toLowerCase(Locale.ROOT));

    static final int SNIPPET_LIMIT = 2000;
    /** Read at most this much of the target's answer; the rest is dropped unread. */
    static final int SNIPPET_BYTES = SNIPPET_LIMIT * 4;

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
    private final Duration timeout;

    public Forwarder(HermesProperties properties) {
        this.timeout = properties.forward().timeout();
        this.client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(timeout)
                .build();
    }

    /** The hop count a capture arrived with, from its stored headers; 0 when it came straight from a sender. */
    public static int hops(List<Header> headers) {
        String value = HeaderCodec.first(headers, HOPS_HEADER);
        if (value == null) return 0;
        try {
            return Math.max(0, Integer.parseInt(value.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public Attempt send(CapturedRequest request, String url) {
        long start = System.nanoTime();
        HttpRequest outgoing;
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(timeout);
            List<Header> headers = HeaderCodec.read(request.getHeaders());
            for (Header h : headers) {
                if (SKIPPED_HEADERS.contains(h.name().toLowerCase(Locale.ROOT))) continue;
                try {
                    builder.header(h.name(), h.value());
                } catch (IllegalArgumentException e) {
                    // The JDK refuses a few more names and odd values; the target can live without them.
                }
            }
            builder.header(REQUEST_ID_HEADER, String.valueOf(request.getId()));
            builder.header(HOPS_HEADER, String.valueOf(hops(headers) + 1));
            byte[] body = request.getBody();
            builder.method(
                    request.getMethod(),
                    body.length == 0 ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
            outgoing = builder.build();
        } catch (IllegalArgumentException e) {
            return new Attempt(null, "bad target URL: " + e.getMessage(), millisSince(start), null);
        }

        // The client's own timeout stops once the status line is in, so a target that dribbles its body could hold
        // this thread for ever. One deadline covers the whole exchange instead.
        CompletableFuture<HttpResponse<byte[]>> future =
                client.sendAsync(outgoing, info -> new CappedBody(SNIPPET_BYTES));
        try {
            HttpResponse<byte[]> response = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            return new Attempt(response.statusCode(), null, millisSince(start), snippet(response.body()));
        } catch (TimeoutException e) {
            future.cancel(true);
            return timedOut(start);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            return new Attempt(null, "interrupted", millisSince(start), null);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof HttpTimeoutException) {
                return timedOut(start);
            }
            if (cause instanceof IllegalArgumentException) {
                return new Attempt(null, "bad target URL: " + cause.getMessage(), millisSince(start), null);
            }
            return new Attempt(null, describe(cause), millisSince(start), null);
        }
    }

    private Attempt timedOut(long start) {
        return new Attempt(null, "timed out after " + timeout.toMillis() + " ms", millisSince(start), null);
    }

    private static String describe(Throwable e) {
        // The JDK wraps the interesting part, e.g. ConnectException inside an IOException with no message.
        Throwable t = e;
        while ((t.getMessage() == null || t.getMessage().isBlank()) && t.getCause() != null) {
            t = t.getCause();
        }
        String message = t.getMessage();
        if (message == null || message.isBlank()) {
            message = t.getClass().getSimpleName();
        } else if (t instanceof IOException && !(t.getClass() == IOException.class)) {
            message = t.getClass().getSimpleName() + ": " + message;
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }

    private static String snippet(byte[] body) {
        if (body == null || body.length == 0) return null;
        String text = new String(body, StandardCharsets.UTF_8);
        return text.length() > SNIPPET_LIMIT ? text.substring(0, SNIPPET_LIMIT) : text;
    }

    private static long millisSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    /** Keeps the first {@code limit} bytes of a response body and stops reading after that. */
    static final class CappedBody implements HttpResponse.BodySubscriber<byte[]> {

        private final int limit;
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private Flow.Subscription subscription;

        CappedBody(int limit) {
            this.limit = limit;
        }

        @Override
        public void onSubscribe(Flow.Subscription s) {
            subscription = s;
            s.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(List<ByteBuffer> items) {
            for (ByteBuffer buffer : items) {
                int take = Math.min(buffer.remaining(), limit - out.size());
                if (take > 0) {
                    byte[] chunk = new byte[take];
                    buffer.get(chunk);
                    out.write(chunk, 0, take);
                }
            }
            if (out.size() >= limit && !result.isDone()) {
                result.complete(out.toByteArray());
                subscription.cancel();
            }
        }

        @Override
        public void onError(Throwable throwable) {
            result.completeExceptionally(throwable);
        }

        @Override
        public void onComplete() {
            result.complete(out.toByteArray());
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return result;
        }
    }
}
