package io.github.ryanputraa.kurir.capture;

import io.github.ryanputraa.kurir.forward.DeliveryView;
import io.github.ryanputraa.kurir.inbox.InboxService;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
public class RequestController {

    public record ReplayBody(String url) {}

    private final RequestService service;
    private final InboxService inboxes;
    private final LiveFeed feed;

    public RequestController(RequestService service, InboxService inboxes, LiveFeed feed) {
        this.service = service;
        this.inboxes = inboxes;
        this.feed = feed;
    }

    /** Newest first. Pass the last id you got as {@code before} for the next page. */
    @GetMapping("/api/inboxes/{id}/requests")
    public List<RequestSummary> list(
            @PathVariable long id,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "50") int limit) {
        return service.page(id, before, limit);
    }

    @GetMapping(path = "/api/inboxes/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable long id) {
        inboxes.get(id);
        return feed.subscribe(id);
    }

    @GetMapping("/api/requests/{id}")
    public RequestDetail detail(@PathVariable long id) {
        return service.detail(id);
    }

    /** The body exactly as it arrived, for downloading files and anything else that isn't text. */
    @GetMapping("/api/requests/{id}/raw")
    public ResponseEntity<byte[]> raw(@PathVariable long id) {
        CapturedRequest r = service.get(id);
        MediaType type;
        try {
            type = r.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(r.getContentType());
        } catch (IllegalArgumentException e) {
            type = MediaType.APPLICATION_OCTET_STREAM;
        }
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"request-" + id + ".bin\"")
                .header("X-Content-Type-Options", "nosniff")
                .body(r.getBody());
    }

    @DeleteMapping("/api/requests/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        service.delete(id);
    }

    @PostMapping("/api/requests/{id}/replay")
    public DeliveryView replay(@PathVariable long id, @RequestBody(required = false) ReplayBody body) {
        return service.replay(id, body == null ? null : body.url());
    }
}
