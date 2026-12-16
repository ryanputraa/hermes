package io.github.ryanputraa.kurir.capture;

import io.github.ryanputraa.kurir.config.KurirProperties;
import io.github.ryanputraa.kurir.forward.ForwardService;
import io.github.ryanputraa.kurir.forward.Targets;
import io.github.ryanputraa.kurir.inbox.Inbox;
import io.github.ryanputraa.kurir.inbox.InboxRepository;
import io.github.ryanputraa.kurir.signature.SignatureResult;
import io.github.ryanputraa.kurir.signature.SignatureStatus;
import io.github.ryanputraa.kurir.signature.SignatureVerifier;
import io.github.ryanputraa.kurir.web.NotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.springframework.data.domain.PageRequest;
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
    private final KurirProperties properties;
    private final Clock clock;

    public CaptureService(
            InboxRepository inboxes,
            CapturedRequestRepository requests,
            LiveFeed feed,
            ForwardService forwarding,
            KurirProperties properties,
            Clock clock) {
        this.inboxes = inboxes;
        this.requests = requests;
        this.feed = feed;
        this.forwarding = forwarding;
        this.properties = properties;
        this.clock = clock;
    }

    // Column sizes from the schema. Tomcat's 8 KB header limit keeps real requests well inside them, but a raised
    // server.max-http-request-header-size or an odd sender shouldn't turn into a database error.
    static final int MAX_METHOD = 16;
    static final int MAX_PATH = 2048;
    static final int MAX_QUERY = 8192;
    static final int MAX_HEADERS_JSON = 65536;
    static final int MAX_CONTENT_TYPE = 300;
    static final int MAX_REMOTE_ADDR = 100;

    public Captured capture(String slug, String path, HttpServletRequest http) throws IOException {
        Inbox inbox = inboxes.findBySlug(slug).orElseThrow(() -> new NotFoundException("no inbox called " + slug));

        String method = http.getMethod();
        if (method.length() > MAX_METHOD) {
            throw new RejectedCaptureException(HttpStatus.NOT_IMPLEMENTED, "method names are limited to " + MAX_METHOD + " characters");
        }
        if (path.length() > MAX_PATH) {
            throw new RejectedCaptureException(HttpStatus.URI_TOO_LONG, "the path after the inbox is limited to " + MAX_PATH + " characters");
        }
        String query = http.getQueryString();
        if (query != null && query.length() > MAX_QUERY) {
            throw new RejectedCaptureException(HttpStatus.URI_TOO_LONG, "the query string is limited to " + MAX_QUERY + " characters");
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
            throw new RejectedCaptureException(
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

        // A cut body can't match its signature, so say that rather than calling it forged.
        SignatureResult signature = request.isTruncated() && inbox.getSignatureSecret() != null
                ? new SignatureResult(SignatureStatus.INVALID, "body was cut at the size limit")
                : SignatureVerifier.verify(
                        inbox.getSignatureScheme(),
                        inbox.getSignatureSecret(),
                        inbox.getSignatureHeader(),
                        name -> HeaderCodec.first(headers, name),
                        bytes,
                        clock.instant());
        request.setSignature(signature.status(), signature.detail());

        CapturedRequest saved = requests.save(request);
        trim(inbox);
        feed.publish(RequestSummary.of(saved));

        String forwardUrl = inbox.activeForwardUrl();
        if (forwardUrl != null) {
            forwarding.forwardLater(saved.getId(), Targets.join(forwardUrl, path, saved.getQuery()));
        }
        return new Captured(inbox, saved);
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    /** Keeps only the newest {@code maxRequests} requests of the inbox. */
    void trim(Inbox inbox) {
        List<Long> cut = requests.idsNewestFirst(inbox.getId(), PageRequest.of(inbox.getMaxRequests(), 1));
        if (!cut.isEmpty()) {
            requests.deleteUpTo(inbox.getId(), cut.getFirst());
        }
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
