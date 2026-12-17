package io.github.ryanputraa.hermes.inbox;

import io.github.ryanputraa.hermes.capture.CapturedRequestRepository;
import io.github.ryanputraa.hermes.capture.LiveFeed;
import io.github.ryanputraa.hermes.web.InvalidInputException;
import io.github.ryanputraa.hermes.web.NotFoundException;
import java.net.URI;
import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InboxService {

    private final InboxRepository inboxes;
    private final CapturedRequestRepository requests;
    private final LiveFeed feed;
    private final Clock clock;
    private final SlugGenerator slugs = new SlugGenerator();

    public InboxService(InboxRepository inboxes, CapturedRequestRepository requests, LiveFeed feed, Clock clock) {
        this.inboxes = inboxes;
        this.requests = requests;
        this.feed = feed;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<InboxView> list() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : requests.countPerInbox()) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return inboxes.findAllByOrderByCreatedAtDescIdDesc().stream()
                .map(i -> InboxView.of(i, counts.getOrDefault(i.getId(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public InboxView view(long id) {
        Inbox inbox = get(id);
        return InboxView.of(inbox, requests.countByInboxId(id));
    }

    @Transactional(readOnly = true)
    public Inbox get(long id) {
        return inboxes.findById(id).orElseThrow(() -> new NotFoundException("no inbox with id " + id));
    }

    @Transactional
    public InboxView create(InboxRequest body) {
        String slug = body.slug();
        if (slug == null) {
            do {
                slug = slugs.next();
            } while (inboxes.existsBySlug(slug));
        } else if (inboxes.existsBySlug(slug)) {
            throw new InvalidInputException(Map.of("slug", "already taken"));
        }
        Inbox inbox = new Inbox(slug, body.name().trim(), clock.instant());
        apply(inbox, body);
        return InboxView.of(inboxes.save(inbox), 0);
    }

    @Transactional
    public InboxView update(long id, InboxRequest body) {
        Inbox inbox = get(id);
        if (body.slug() != null && !body.slug().equals(inbox.getSlug())) {
            throw new InvalidInputException(Map.of("slug", "can't be changed after the inbox is made"));
        }
        inbox.setName(body.name().trim());
        apply(inbox, body);
        // A lower limit applies now, not only once the next request arrives.
        requests.trim(id, inbox.getMaxRequests());
        return InboxView.of(inbox, requests.countByInboxId(id));
    }

    @Transactional
    public void delete(long id) {
        inboxes.delete(get(id));
        feed.closeInbox(id);
    }

    @Transactional
    public long clear(long id) {
        get(id);
        return requests.deleteByInbox(id);
    }

    private static void apply(Inbox inbox, InboxRequest body) {
        if (body.responseStatus() != null) inbox.setResponseStatus(body.responseStatus());
        if (body.responseContentType() != null) inbox.setResponseContentType(body.responseContentType().trim());
        if (body.responseBody() != null) inbox.setResponseBody(body.responseBody());
        if (body.forwardUrl() != null) inbox.setForwardUrl(blankToNull(body.forwardUrl()));
        if (body.forwardEnabled() != null) inbox.setForwardEnabled(body.forwardEnabled());
        if (body.maxRequests() != null) inbox.setMaxRequests(body.maxRequests());
        if (body.signatureScheme() != null) inbox.setSignatureScheme(body.signatureScheme());
        // An empty string clears the secret; null leaves it alone, since the API never sends it back.
        if (body.signatureSecret() != null) inbox.setSignatureSecret(blankToNull(body.signatureSecret()));
        if (body.signatureHeader() != null) inbox.setSignatureHeader(blankToNull(body.signatureHeader()));
        check(inbox);
    }

    static void check(Inbox inbox) {
        Map<String, String> problems = new LinkedHashMap<>();
        if (inbox.getForwardUrl() != null && !isHttpUrl(inbox.getForwardUrl())) {
            problems.put("forwardUrl", "must be an http or https URL");
        }
        if (inbox.isForwardEnabled() && inbox.getForwardUrl() == null) {
            problems.put("forwardUrl", "set a URL before turning forwarding on");
        }
        if (inbox.getSignatureScheme() != SignatureScheme.NONE && inbox.getSignatureSecret() == null) {
            problems.put("signatureSecret", "needed to check " + inbox.getSignatureScheme() + " signatures");
        }
        if (inbox.getSignatureScheme() == SignatureScheme.HMAC && inbox.getSignatureHeader() == null) {
            problems.put("signatureHeader", "name the header that carries the signature");
        }
        if (inbox.getSignatureHeader() != null && !HEADER_NAME.matcher(inbox.getSignatureHeader()).matches()) {
            problems.put("signatureHeader", "not a valid header name");
        }
        if (!isMediaType(inbox.getResponseContentType())) {
            problems.put("responseContentType", "must be a content type such as application/json");
        }
        if (!problems.isEmpty()) {
            throw new InvalidInputException(problems);
        }
    }

    // RFC 9110 token characters.
    private static final Pattern HEADER_NAME = Pattern.compile("[A-Za-z0-9!#$%&'*+.^_`|~-]+");

    static boolean isMediaType(String value) {
        if (value == null || value.isBlank()) return false;
        try {
            MediaType.parseMediaType(value);
            return true;
        } catch (InvalidMediaTypeException e) {
            return false;
        }
    }

    public static boolean isHttpUrl(String value) {
        try {
            URI uri = URI.create(value);
            return ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) && uri.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
