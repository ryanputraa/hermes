package io.github.ryanputraa.kurir.capture;

import io.github.ryanputraa.kurir.inbox.Inbox;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The public side: any method to {@code /h/<slug>} or below it is stored and answered with the inbox's reply. */
@RestController
public class CaptureController {

    private final CaptureService service;

    public CaptureController(CaptureService service) {
        this.service = service;
    }

    @RequestMapping({"/h/{slug}", "/h/{slug}/**"})
    public ResponseEntity<byte[]> capture(@PathVariable String slug, HttpServletRequest request) throws IOException {
        String prefix = request.getContextPath() + "/h/" + slug;
        String uri = request.getRequestURI();
        String path = uri.length() > prefix.length() ? uri.substring(prefix.length()) : "";

        CaptureService.Captured captured = service.capture(slug, path, request);
        Inbox inbox = captured.inbox();
        return ResponseEntity.status(inbox.getResponseStatus())
                .header(HttpHeaders.CONTENT_TYPE, inbox.getResponseContentType())
                .header("X-Kurir-Request-Id", String.valueOf(captured.request().getId()))
                .body(inbox.getResponseBody().getBytes(StandardCharsets.UTF_8));
    }
}
