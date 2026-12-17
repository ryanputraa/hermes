package io.github.ryanputraa.hermes.config;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** The token that guards the admin API. Generated at startup when none is configured. */
@Component
public class AdminToken {

    private static final Logger log = LoggerFactory.getLogger(AdminToken.class);

    private final String value;

    public AdminToken(HermesProperties properties) {
        String configured = properties.adminToken();
        if (configured == null || configured.isBlank()) {
            byte[] bytes = new byte[24];
            new SecureRandom().nextBytes(bytes);
            value = HexFormat.of().formatHex(bytes);
            log.warn("No hermes.admin-token set. Generated one for this run: {}", value);
        } else {
            value = configured.trim();
        }
    }

    /** Compares in constant time so the check doesn't leak how much of a guess was right. */
    public boolean matches(String candidate) {
        if (candidate == null) {
            return false;
        }
        return MessageDigest.isEqual(
                value.getBytes(StandardCharsets.UTF_8), candidate.getBytes(StandardCharsets.UTF_8));
    }
}
