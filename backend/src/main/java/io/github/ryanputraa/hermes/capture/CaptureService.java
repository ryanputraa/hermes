package io.github.ryanputraa.hermes.capture;

import io.github.ryanputraa.hermes.config.HermesProperties;
import io.github.ryanputraa.hermes.forward.ForwardService;
import io.github.ryanputraa.hermes.forward.Forwarder;
import io.github.ryanputraa.hermes.forward.Targets;
import io.github.ryanputraa.hermes.inbox.Inbox;
import io.github.ryanputraa.hermes.inbox.InboxRepository;
import io.github.ryanputraa.hermes.signature.SignatureResult;
import io.github.ryanputraa.hermes.signature.SignatureStatus;
import io.github.ryanputraa.hermes.signature.SignatureVerifier;
import io.github.ryanputraa.hermes.web.NotFoundException;
import io.github.ryanputraa.hermes.web.StatusException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class CaptureService {

    /** What the capture endpoint needs to answer the sender. */
    public record Captured(Inbox inbox, CapturedRequest request) {}

    private final InboxRepository inboxes;
    private final CapturedRequestRepository requests;
    private final LiveFeed feed;
    private final ForwardService forwarding;
    private final RequestService summaries;
    private final HermesProperties properties;
    private final Clock clock;

    public CaptureService(
            InboxRepository inboxes,
            CapturedRequestRepository requests,
            LiveFeed feed,
            ForwardService forwarding,
            RequestService summaries,
            HermesProperties properties,
            Clock clock) {
        this.inboxes = inboxes;
        this.requests = requests;
        this.feed = feed;
        this.forwarding = forwarding;
        this.summaries = summaries;
        this.properties = properties;
        this.clock = clock;
    }

    // Column sizes from the schema. Tomcat's 8 KB header limit keeps real requests well inside them, but a raised
    // server.max-http-request-header-size or an odd sender shouldn't turn into a database error.
    static final int MAX_METHOD = 16;
    /** Requests that have been through this many Hermes inboxes are stored but not forwarded again. */
    static final int MAX_HOPS = 5;
    static final int MAX_PATH = 2048;
    static final int MAX_QUERY = 8192;
    static final int MAX_HEADERS_JSON = 65536;
    static final int MAX_CONTENT_TYPE = 300;
    static final int MAX_REMOTE_ADDR = 100;

    public Captured capture(String slug, String path, HttpServletRequest http) throws IOException {
        Inbox inbox = inboxes.findBySlug(slug).orElseThrow(() -> new NotFoundException("no inbox called " + slug));

        String method = http.getMethod();
        if (method.length() > MAX_METHOD) {
            throw new StatusException(HttpStatus.NOT_IMPLEMENTED, "method names are limited to " + MAX_METHOD + " characters");
        }
        if (path.length() > MAX_PATH) {
            throw new StatusException(HttpStatus.URI_TOO_LONG, "the path after the inbox is limited to " + MAX_PATH + " characters");
        }
        String query = http.getQueryString();
        if (query != null && query.length() > MAX_QUERY) {
            throw new StatusException(HttpStatus.URI_TOO_LONG, "the query string is limited to " + MAX_QUERY + " characters");
        }

        long limit = properties.maxBodySize().toBytes();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        long size = copy(http.getInputStream(), body, limit);
        byte[] bytes = body.toByteArray();

        List<Header> headers = new ArrayList<>();
        for (String name : Collections.list(http.getHeaderNames())) {
            for (String value : Collections.list(http.getHeaders(name))) {
                headers.add(new Header(name, value));
            }
        }
        String headerJson = HeaderCodec.write(headers);
        if (headerJson.length() > MAX_HEADERS_JSON) {
            throw new StatusException(
                    HttpStatus.REQUEST_HEADER_FIELDS_TOO_LARGE, "the headers are too large to store");
        }

        CapturedRequest request = new CapturedRequest(
                inbox,
                method,
                path,
                query,
                headerJson,
                // Only for display; the full value is still in the headers.
                cut(http.getContentType(), MAX_CONTENT_TYPE),
                bytes,
                size,
                size > bytes.length,
                cut(http.getRemoteAddr(), MAX_REMOTE_ADDR),
                clock.instant());

        SignatureResult signature = SignatureVerifier.verify(
                inbox.getSignatureScheme(),
                inbox.getSignatureSecret(),
                inbox.getSignatureHeader(),
                name -> HeaderCodec.first(headers, name),
                bytes,
                clock.instant());
        // A cut body can't match its signature, so say that rather than calling it forged.
        if (request.isTruncated() && signature.status() == SignatureStatus.INVALID) {
            signature = new SignatureResult(
                    SignatureStatus.INVALID, "body was cut at hermes.max-body-size, so the signature can't be checked");
        }
        request.setSignature(signature.status(), signature.detail());

        CapturedRequest saved = requests.save(request);
        requests.trim(inbox.getId(), inbox.getMaxRequests());

        String forwardUrl = inbox.activeForwardUrl();
        String target = null;
        if (forwardUrl != null) {
            String joined = Targets.join(forwardUrl, path, saved.getQuery());
            int hops = Forwarder.hops(headers);
            if (saved.isTruncated()) {
                forwarding.skip(saved.getId(), joined, "not sent: the body was cut at hermes.max-body-size");
            } else if (hops >= MAX_HOPS) {
                forwarding.skip(saved.getId(), joined,
                        "not sent: it has already passed through " + hops + " Hermes inboxes, which looks like a loop");
            } else {
                target = joined;
            }
        }

        // Announce the request before forwarding starts, so its updates can't overtake it on the live feed.
        RequestSummary summary = summaries.summarize(List.of(saved)).getFirst();
        if (target != null) {
            summary = summary.withForward(new ForwardStatus(ForwardStatus.SENDING, null, 0, null, null));
        }
        feed.publish(summary);
        if (target != null) {
            forwarding.forwardLater(saved.getId(), target);
        }
        return new Captured(inbox, saved);
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    /** Reads up to {@code limit} bytes into {@code out} and returns how many the sender sent in all. */
    static long copy(InputStream in, ByteArrayOutputStream out, long limit) throws IOException {
        byte[] buffer = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buffer)) != -1) {
            long room = limit - total;
            if (room > 0) {
                out.write(buffer, 0, (int) Math.min(n, room));
            }
            total += n;
        }
        return total;
    }
}
