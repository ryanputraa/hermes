package io.github.ryanputraa.kurir.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Requires {@code Authorization: Bearer <token>} on everything under {@code /api}. The capture endpoints under
 * {@code /h/} stay open, since that's the point of them.
 *
 * <p>Browsers can't set headers on an {@code EventSource}, so the live stream also takes the token as a
 * {@code ?token=} query parameter. Nothing else does, to keep the token out of access logs where possible.
 */
@Component
public class AdminTokenFilter extends OncePerRequestFilter {

    private final AdminToken token;

    public AdminTokenFilter(AdminToken token) {
        this.token = token;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !path(request).startsWith("/api/");
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        String candidate = header != null && header.startsWith("Bearer ") ? header.substring(7).trim() : null;
        if (candidate == null && path(request).endsWith("/stream")) {
            candidate = request.getParameter("token");
        }
        if (!token.matches(candidate)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"error\":\"missing or wrong admin token\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private static String path(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
}
