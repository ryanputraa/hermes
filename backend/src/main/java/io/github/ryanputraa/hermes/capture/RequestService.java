package io.github.ryanputraa.hermes.capture;

import io.github.ryanputraa.hermes.forward.Delivery;
import io.github.ryanputraa.hermes.forward.DeliveryRecorded;
import io.github.ryanputraa.hermes.forward.DeliveryRepository;
import io.github.ryanputraa.hermes.forward.DeliveryView;
import io.github.ryanputraa.hermes.forward.ForwardService;
import io.github.ryanputraa.hermes.forward.Targets;
import io.github.ryanputraa.hermes.inbox.Inbox;
import io.github.ryanputraa.hermes.inbox.InboxRepository;
import io.github.ryanputraa.hermes.inbox.InboxService;
import io.github.ryanputraa.hermes.web.InvalidInputException;
import io.github.ryanputraa.hermes.web.NotFoundException;
import io.github.ryanputraa.hermes.web.StatusException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RequestService {

    public static final int MAX_PAGE = 200;

    private final CapturedRequestRepository requests;
    private final InboxRepository inboxes;
    private final DeliveryRepository deliveries;
    private final ForwardService forwarding;
    private final LiveFeed feed;

    public RequestService(
            CapturedRequestRepository requests,
            InboxRepository inboxes,
            DeliveryRepository deliveries,
            ForwardService forwarding,
            LiveFeed feed) {
        this.requests = requests;
        this.inboxes = inboxes;
        this.deliveries = deliveries;
        this.forwarding = forwarding;
        this.feed = feed;
    }

    @Transactional(readOnly = true)
    public List<RequestSummary> page(long inboxId, Long before, int limit) {
        if (!inboxes.existsById(inboxId)) {
            throw new NotFoundException("no inbox with id " + inboxId);
        }
        int size = Math.clamp(limit, 1, MAX_PAGE);
        long cursor = before == null ? Long.MAX_VALUE : before;
        return summarize(requests.page(inboxId, cursor, PageRequest.of(0, size)));
    }

    /** Summaries with their forwarding state, looked up in one query for the whole list. */
    @Transactional(readOnly = true)
    public List<RequestSummary> summarize(List<CapturedRequest> list) {
        if (list.isEmpty()) return List.of();
        Map<Long, Delivery> last = new HashMap<>();
        for (Delivery d : deliveries.findByRequestIdInOrderByIdAsc(list.stream().map(CapturedRequest::getId).toList())) {
            last.put(d.getRequestId(), d);
        }
        return list.stream()
                .map(r -> RequestSummary.of(r, ForwardStatus.of(last.get(r.getId()), forwarding.inFlight(r.getId()))))
                .toList();
    }

    /** Tells open inbox pages that a request's forwarding state changed. */
    @EventListener
    @Transactional(readOnly = true)
    public void onDelivery(DeliveryRecorded event) {
        requests.findWithInbox(event.requestId())
                .ifPresent(r -> feed.publishUpdate(summarize(List.of(r)).getFirst()));
    }

    @Transactional(readOnly = true)
    public RequestDetail detail(long id) {
        CapturedRequest r = get(id);
        List<DeliveryView> tries = deliveries.findByRequestIdOrderByIdAsc(id).stream()
                .map(DeliveryView::of)
                .toList();
        return new RequestDetail(
                r.getId(),
                r.getInbox().getId(),
                r.getInbox().getSlug(),
                r.getMethod(),
                r.getPath(),
                r.getQuery(),
                HeaderCodec.read(r.getHeaders()),
                r.getContentType(),
                Body.of(r.getBody()),
                r.getBodySize(),
                r.isTruncated(),
                r.getRemoteAddr(),
                r.getReceivedAt(),
                r.getSignatureStatus(),
                r.getSignatureDetail(),
                tries);
    }

    @Transactional(readOnly = true)
    public CapturedRequest get(long id) {
        return requests.findById(id).orElseThrow(() -> new NotFoundException("no request with id " + id));
    }

    @Transactional
    public void delete(long id) {
        requests.delete(get(id));
    }

    /**
     * Sends a stored request again. With no URL it goes where the inbox forwards to, path and query added, even
     * when forwarding is switched off; a URL given here is used exactly as written.
     */
    public DeliveryView replay(long id, String url) {
        CapturedRequest stored = get(id);
        if (stored.isTruncated()) {
            throw new StatusException(HttpStatus.CONFLICT,
                    "the body was cut at hermes.max-body-size when it arrived, so it can't be sent on as it was");
        }
        String target;
        if (url != null && !url.isBlank()) {
            if (!InboxService.isHttpUrl(url.trim())) {
                throw new InvalidInputException(Map.of("url", "must be an http or https URL"));
            }
            target = url.trim();
        } else {
            target = defaultTarget(id);
        }
        return forwarding.replay(id, target);
    }

    private String defaultTarget(long id) {
        CapturedRequest r = requests.findWithInbox(id).orElseThrow(() -> new NotFoundException("no request with id " + id));
        Inbox inbox = r.getInbox();
        if (inbox.getForwardUrl() == null) {
            throw new InvalidInputException(Map.of("url", "give a URL, or set a forward URL on the inbox"));
        }
        return Targets.join(inbox.getForwardUrl(), r.getPath(), r.getQuery());
    }
}
