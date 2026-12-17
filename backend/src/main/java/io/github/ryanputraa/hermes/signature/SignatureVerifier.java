package io.github.ryanputraa.hermes.signature;

import io.github.ryanputraa.hermes.inbox.SignatureScheme;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Checks webhook signatures the way the common senders make them. Every comparison runs in constant time.
 *
 * <p>Headers come in through a lookup function so this class doesn't care how they were stored; the lookup gets a
 * lowercase name and returns the first value, or null.
 */
public final class SignatureVerifier {

    /** How far a signed timestamp may be from now before it's refused, as Stripe and Standard Webhooks advise. */
    public static final Duration TOLERANCE = Duration.ofMinutes(5);

    private SignatureVerifier() {}

    public static SignatureResult verify(
            SignatureScheme scheme,
            String secret,
            String headerName,
            Function<String, String> header,
            byte[] body,
            Instant now) {
        if (scheme == null || scheme == SignatureScheme.NONE || secret == null) {
            return SignatureResult.UNCHECKED;
        }
        return switch (scheme) {
            case GITHUB -> github(secret, header, body);
            case STRIPE -> stripe(secret, header, body, now);
            case STANDARD -> standard(secret, header, body, now);
            case HMAC -> hmac(secret, headerName == null ? "x-signature" : headerName, header, body);
            case NONE -> SignatureResult.UNCHECKED;
        };
    }

    static SignatureResult github(String secret, Function<String, String> header, byte[] body) {
        String value = header.apply("x-hub-signature-256");
        if (value == null) {
            return SignatureResult.missing("X-Hub-Signature-256");
        }
        if (!value.startsWith("sha256=")) {
            return SignatureResult.invalid("X-Hub-Signature-256 should start with sha256=");
        }
        byte[] given = decodeHex(value.substring(7));
        if (given == null) {
            return SignatureResult.invalid("X-Hub-Signature-256 isn't hex");
        }
        return MessageDigest.isEqual(given, hmacSha256(utf8(secret), body))
                ? SignatureResult.valid("sha256 matches")
                : SignatureResult.invalid("sha256 doesn't match the body; check the secret");
    }

    static SignatureResult stripe(String secret, Function<String, String> header, byte[] body, Instant now) {
        String value = header.apply("stripe-signature");
        if (value == null) {
            return SignatureResult.missing("Stripe-Signature");
        }
        Long timestamp = null;
        List<byte[]> signatures = new ArrayList<>();
        for (String part : value.split(",")) {
            int eq = part.indexOf('=');
            if (eq < 0) continue;
            String key = part.substring(0, eq).trim();
            String val = part.substring(eq + 1).trim();
            if (key.equals("t")) {
                timestamp = parseLong(val);
            } else if (key.equals("v1")) {
                byte[] sig = decodeHex(val);
                if (sig != null) signatures.add(sig);
            }
        }
        if (timestamp == null) {
            return SignatureResult.invalid("Stripe-Signature has no t= timestamp");
        }
        if (signatures.isEmpty()) {
            return SignatureResult.invalid("Stripe-Signature has no v1= signature");
        }
        byte[] expected = hmacSha256(utf8(secret), concat(utf8(timestamp + "."), body));
        boolean match = false;
        for (byte[] sig : signatures) {
            match |= MessageDigest.isEqual(sig, expected);
        }
        if (!match) {
            return SignatureResult.invalid("v1 doesn't match; check the signing secret (whsec_...)");
        }
        return outsideTolerance(timestamp, now)
                ? SignatureResult.invalid("signature matches but the timestamp is more than 5 minutes off")
                : SignatureResult.valid("v1 matches");
    }

    static SignatureResult standard(String secret, Function<String, String> header, byte[] body, Instant now) {
        String id = header.apply("webhook-id");
        String ts = header.apply("webhook-timestamp");
        String sigs = header.apply("webhook-signature");
        if (sigs == null) {
            return SignatureResult.missing("webhook-signature");
        }
        if (id == null || ts == null) {
            return SignatureResult.invalid("webhook-id and webhook-timestamp are both needed");
        }
        Long timestamp = parseLong(ts);
        if (timestamp == null) {
            return SignatureResult.invalid("webhook-timestamp isn't a number");
        }
        byte[] key = standardKey(secret);
        if (key == null) {
            return SignatureResult.invalid("the inbox secret isn't valid base64 (expected whsec_...)");
        }
        byte[] expected = hmacSha256(key, concat(utf8(id + "." + ts + "."), body));
        boolean match = false;
        for (String entry : sigs.trim().split(" +")) {
            if (!entry.startsWith("v1,")) continue;
            byte[] sig = decodeBase64(entry.substring(3));
            if (sig != null) match |= MessageDigest.isEqual(sig, expected);
        }
        if (!match) {
            return SignatureResult.invalid("no v1 signature matches; check the secret");
        }
        return outsideTolerance(timestamp, now)
                ? SignatureResult.invalid("signature matches but webhook-timestamp is more than 5 minutes off")
                : SignatureResult.valid("v1 matches");
    }

    static SignatureResult hmac(String secret, String headerName, Function<String, String> header, byte[] body) {
        String value = header.apply(headerName.toLowerCase(Locale.ROOT));
        if (value == null) {
            return SignatureResult.missing(headerName);
        }
        String raw = value.trim();
        int eq = raw.indexOf('=');
        if (eq > 0 && raw.substring(0, eq).equalsIgnoreCase("sha256")) {
            raw = raw.substring(eq + 1);
        }
        byte[] expected = hmacSha256(utf8(secret), body);
        byte[] asHex = decodeHex(raw);
        if (asHex != null && MessageDigest.isEqual(asHex, expected)) {
            return SignatureResult.valid("hex HMAC-SHA256 matches");
        }
        byte[] asBase64 = decodeBase64(raw);
        if (asBase64 == null) {
            asBase64 = decodeBase64Url(raw);
        }
        if (asBase64 != null && MessageDigest.isEqual(asBase64, expected)) {
            return SignatureResult.valid("base64 HMAC-SHA256 matches");
        }
        return SignatureResult.invalid("HMAC-SHA256 doesn't match as hex or base64; check the secret");
    }

    /** Signs a body the way {@link #standard} checks it. Handy for tests and for the README example. */
    public static String signStandard(String secret, String id, long timestamp, byte[] body) {
        byte[] key = standardKey(secret);
        if (key == null) throw new IllegalArgumentException("secret isn't base64");
        byte[] mac = hmacSha256(key, concat(utf8(id + "." + timestamp + "."), body));
        return "v1," + Base64.getEncoder().encodeToString(mac);
    }

    public static byte[] hmacSha256(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.length == 0 ? new byte[1] : key, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HmacSHA256 isn't available", e);
        }
    }

    private static byte[] standardKey(String secret) {
        String s = secret.startsWith("whsec_") ? secret.substring(6) : secret;
        return decodeBase64(s);
    }

    private static boolean outsideTolerance(long unixSeconds, Instant now) {
        return Math.abs(now.getEpochSecond() - unixSeconds) > TOLERANCE.toSeconds();
    }

    private static byte[] decodeHex(String s) {
        try {
            return s.length() % 2 == 0 && !s.isEmpty() ? HexFormat.of().parseHex(s.toLowerCase(Locale.ROOT)) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static byte[] decodeBase64(String s) {
        try {
            return s.isEmpty() ? null : Base64.getDecoder().decode(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static byte[] decodeBase64Url(String s) {
        try {
            return s.isEmpty() ? null : Base64.getUrlDecoder().decode(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Long parseLong(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }
}
