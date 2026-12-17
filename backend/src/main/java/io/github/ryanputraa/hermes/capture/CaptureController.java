package io.github.ryanputraa.hermes.capture;

import io.github.ryanputraa.hermes.inbox.Inbox;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/** The public side: any method to {@code /h/<slug>} or below it is stored and answered with the inbox's reply. */
@RestController
public class CaptureController {

    private final CaptureService service;

    public CaptureController(CaptureService service) {
        this.service = service;
    }

    /**
     * Spring answers OPTIONS itself for mappings that don't name it, so it gets a mapping of its own; otherwise an
     * OPTIONS request would never be stored.
     */
    @RequestMapping(value = {"/h/{slug}", "/h/{slug}/**"}, method = RequestMethod.OPTIONS)
    public ResponseEntity<byte[]> captureOptions(@PathVariable String slug, HttpServletRequest request)
            throws IOException {
        return capture(slug, request);
    }

    @RequestMapping({"/h/{slug}", "/h/{slug}/**"})
    public ResponseEntity<byte[]> capture(@PathVariable String slug, HttpServletRequest request) throws IOException {
        CaptureService.Captured captured = service.capture(slug, subPath(request), request);
        Inbox inbox = captured.inbox();
        return ResponseEntity.status(inbox.getResponseStatus())
                .header(HttpHeaders.CONTENT_TYPE, inbox.getResponseContentType())
                .header("X-Hermes-Request-Id", String.valueOf(captured.request().getId()))
                .body(inbox.getResponseBody().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * What came after the slug, as the sender wrote it (still percent-encoded), so forwarding passes it on unchanged.
     * Cut from the raw URI by position rather than by the decoded slug, which may be spelled differently there.
     */
    static String subPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        int start = request.getContextPath().length() + "/h/".length();
        int slash = uri.indexOf('/', start);
        return slash < 0 ? "" : uri.substring(slash);
    }
}
