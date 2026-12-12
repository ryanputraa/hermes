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

    public Captured capture(String slug, String path, HttpServletRequest http) throws IOException {
        Inbox inbox = inboxes.findBySlug(slug).orElseThrow(() -> new NotFoundException("no inbox called " + slug));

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

        CapturedRequest request = new CapturedRequest(
                inbox,
                http.getMethod(),
                path,
                http.getQueryString(),
                HeaderCodec.write(headers),
                http.getContentType(),
                bytes,
                size,
                size > bytes.length,
                http.getRemoteAddr(),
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
