package io.github.ryanputraa.hermes.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Requires {@code Authorization: Bearer <token>} on everything under {@code /api}. The capture endpoints under
 * {@code /h/} stay open, since that's the point of them.
 *
 * <p>This is an MVC interceptor rather than a servlet filter on purpose: it is matched against the same decoded,
 * parameter-free path that picks the controller, so {@code /%61pi/inboxes} or {@code /api;x=1/inboxes} can't reach
 * an admin handler without passing through here.
 *
 * <p>Browsers can't set headers on an {@code EventSource}, so the live stream also takes the token as a
 * {@code ?token=} query parameter. Nothing else does, to keep the token out of access logs where possible.
 */
@Component
public class AdminTokenInterceptor implements HandlerInterceptor {

    static final String STREAM_PATTERN = "/api/inboxes/{id}/stream";

    private final AdminToken token;

    public AdminTokenInterceptor(AdminToken token) {
        this.token = token;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (token.matches(candidate(request))) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"error\":\"missing or wrong admin token\"}");
        return false;
    }

    private static String candidate(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        // The scheme name is case-insensitive (RFC 9110, section 11.1).
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return header.substring(7).trim();
        }
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (STREAM_PATTERN.equals(pattern)) {
            return request.getParameter("token");
        }
        return null;
    }
}
