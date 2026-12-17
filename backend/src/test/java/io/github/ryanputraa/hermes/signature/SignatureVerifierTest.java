package io.github.ryanputraa.hermes.signature;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ryanputraa.hermes.inbox.SignatureScheme;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class SignatureVerifierTest {

    private static final byte[] BODY = "{\"event\":\"push\"}".getBytes(StandardCharsets.UTF_8);
    private static final Instant NOW = Instant.parse("2026-03-02T08:00:00Z");
    private static final String SECRET = "s3cret";

    private static Function<String, String> headers(Map<String, String> map) {
        return map::get;
    }

    private static String hex(byte[] mac) {
        return HexFormat.of().formatHex(mac);
    }

    private static byte[] mac(String data) {
        return SignatureVerifier.hmacSha256(SECRET.getBytes(StandardCharsets.UTF_8), data.getBytes(StandardCharsets.UTF_8));
    }

    private static SignatureResult check(SignatureScheme scheme, String secret, String header, Map<String, String> h) {
        return SignatureVerifier.verify(scheme, secret, header, headers(h), BODY, NOW);
    }

    @Test
    void noSchemeMeansUnchecked() {
        assertThat(check(SignatureScheme.NONE, SECRET, null, Map.of()).status()).isEqualTo(SignatureStatus.UNCHECKED);
        assertThat(check(SignatureScheme.GITHUB, null, null, Map.of()).status()).isEqualTo(SignatureStatus.UNCHECKED);
    }

    @Test
    void githubSignatureMatches() {
        String sig = "sha256=" + hex(mac(new String(BODY, StandardCharsets.UTF_8)));
        SignatureResult r = check(SignatureScheme.GITHUB, SECRET, null, Map.of("x-hub-signature-256", sig));
        assertThat(r.status()).isEqualTo(SignatureStatus.VALID);
    }

    @Test
    void githubAcceptsUppercaseHex() {
        String sig = "sha256=" + hex(mac(new String(BODY, StandardCharsets.UTF_8))).toUpperCase();
        assertThat(check(SignatureScheme.GITHUB, SECRET, null, Map.of("x-hub-signature-256", sig)).status())
                .isEqualTo(SignatureStatus.VALID);
    }

    @Test
    void githubWrongSecretIsInvalid() {
        String sig = "sha256=" + hex(mac(new String(BODY, StandardCharsets.UTF_8)));
        SignatureResult r = check(SignatureScheme.GITHUB, "other", null, Map.of("x-hub-signature-256", sig));
        assertThat(r.status()).isEqualTo(SignatureStatus.INVALID);
        assertThat(r.detail()).contains("check the secret");
    }

    @Test
    void githubMissingAndMalformedHeaders() {
        assertThat(check(SignatureScheme.GITHUB, SECRET, null, Map.of()).status()).isEqualTo(SignatureStatus.MISSING);
        assertThat(check(SignatureScheme.GITHUB, SECRET, null, Map.of("x-hub-signature-256", "abc")).detail())
                .contains("sha256=");
        assertThat(check(SignatureScheme.GITHUB, SECRET, null, Map.of("x-hub-signature-256", "sha256=zz")).detail())
                .contains("isn't hex");
    }

    @Test
    void stripeSignatureMatchesWithinTolerance() {
        long t = NOW.getEpochSecond() - 30;
        String v1 = hex(mac(t + "." + new String(BODY, StandardCharsets.UTF_8)));
        SignatureResult r =
                check(SignatureScheme.STRIPE, SECRET, null, Map.of("stripe-signature", "t=" + t + ",v1=" + v1));
        assertThat(r.status()).isEqualTo(SignatureStatus.VALID);
    }

    @Test
    void stripeAcceptsAnyOfSeveralSignatures() {
        long t = NOW.getEpochSecond();
        String good = hex(mac(t + "." + new String(BODY, StandardCharsets.UTF_8)));
        String header = "t=" + t + ",v1=" + "00".repeat(32) + ",v1=" + good + ",v0=ignored";
        assertThat(check(SignatureScheme.STRIPE, SECRET, null, Map.of("stripe-signature", header)).status())
                .isEqualTo(SignatureStatus.VALID);
    }

    @Test
    void stripeOldTimestampIsRefusedEvenWhenTheMacMatches() {
        long t = NOW.getEpochSecond() - 600;
        String v1 = hex(mac(t + "." + new String(BODY, StandardCharsets.UTF_8)));
        SignatureResult r =
                check(SignatureScheme.STRIPE, SECRET, null, Map.of("stripe-signature", "t=" + t + ",v1=" + v1));
        assertThat(r.status()).isEqualTo(SignatureStatus.INVALID);
        assertThat(r.detail()).contains("5 minutes");
    }

    @Test
    void stripeHeaderWithoutPartsIsInvalid() {
        assertThat(check(SignatureScheme.STRIPE, SECRET, null, Map.of("stripe-signature", "v1=ab")).detail())
                .contains("t=");
        assertThat(check(SignatureScheme.STRIPE, SECRET, null, Map.of("stripe-signature", "t=1")).detail())
                .contains("v1=");
        assertThat(check(SignatureScheme.STRIPE, SECRET, null, Map.of()).status()).isEqualTo(SignatureStatus.MISSING);
    }

    @Test
    void standardWebhooksSignatureMatches() {
        String secret = "whsec_" + Base64.getEncoder().encodeToString("k3y-bytes".getBytes(StandardCharsets.UTF_8));
        long t = NOW.getEpochSecond();
        String sig = SignatureVerifier.signStandard(secret, "msg_1", t, BODY);
        SignatureResult r = check(
                SignatureScheme.STANDARD,
                secret,
                null,
                Map.of("webhook-id", "msg_1", "webhook-timestamp", String.valueOf(t), "webhook-signature", "v1,AAAA " + sig));
        assertThat(r.status()).isEqualTo(SignatureStatus.VALID);
    }

    @Test
    void standardWebhooksChecksIdTimestampAndSecret() {
        String secret = "whsec_" + Base64.getEncoder().encodeToString("k3y".getBytes(StandardCharsets.UTF_8));
        long t = NOW.getEpochSecond();
        String sig = SignatureVerifier.signStandard(secret, "msg_1", t, BODY);
        Map<String, String> otherId =
                Map.of("webhook-id", "msg_2", "webhook-timestamp", String.valueOf(t), "webhook-signature", sig);
        assertThat(check(SignatureScheme.STANDARD, secret, null, otherId).status()).isEqualTo(SignatureStatus.INVALID);

        Map<String, String> noId = Map.of("webhook-timestamp", String.valueOf(t), "webhook-signature", sig);
        assertThat(check(SignatureScheme.STANDARD, secret, null, noId).detail()).contains("webhook-id");

        Map<String, String> ok = Map.of("webhook-id", "msg_1", "webhook-timestamp", String.valueOf(t), "webhook-signature", sig);
        assertThat(check(SignatureScheme.STANDARD, "whsec_!!not-base64", null, ok).detail()).contains("base64");

        long old = t - 3600;
        String oldSig = SignatureVerifier.signStandard(secret, "msg_1", old, BODY);
        Map<String, String> stale =
                Map.of("webhook-id", "msg_1", "webhook-timestamp", String.valueOf(old), "webhook-signature", oldSig);
        assertThat(check(SignatureScheme.STANDARD, secret, null, stale).detail()).contains("5 minutes");
    }

    @Test
    void plainHmacTakesHexBase64AndPrefix() {
        byte[] m = mac(new String(BODY, StandardCharsets.UTF_8));
        assertThat(check(SignatureScheme.HMAC, SECRET, "X-Sig", Map.of("x-sig", hex(m))).detail()).startsWith("hex");
        assertThat(check(SignatureScheme.HMAC, SECRET, "X-Sig", Map.of("x-sig", "sha256=" + hex(m))).status())
                .isEqualTo(SignatureStatus.VALID);
        assertThat(check(SignatureScheme.HMAC, SECRET, "X-Sig", Map.of("x-sig", Base64.getEncoder().encodeToString(m)))
                        .detail())
                .startsWith("base64");
        String url = Base64.getUrlEncoder().withoutPadding().encodeToString(m);
        assertThat(check(SignatureScheme.HMAC, SECRET, "X-Sig", Map.of("x-sig", url)).status())
                .isEqualTo(SignatureStatus.VALID);
        assertThat(check(SignatureScheme.HMAC, SECRET, "X-Sig", Map.of("x-sig", "SHA256=" + hex(m).toUpperCase())).status())
                .isEqualTo(SignatureStatus.VALID);
        assertThat(check(SignatureScheme.HMAC, SECRET, "X-Sig", Map.of("x-sig", "nope")).status())
                .isEqualTo(SignatureStatus.INVALID);
        assertThat(check(SignatureScheme.HMAC, SECRET, "X-Sig", Map.of()).detail()).isEqualTo("no X-Sig header");
    }

    @Test
    void stripeToleratesSpacesAndRefusesFutureTimestamps() {
        long t = NOW.getEpochSecond();
        String v1 = hex(mac(t + "." + new String(BODY, StandardCharsets.UTF_8)));
        assertThat(check(SignatureScheme.STRIPE, SECRET, null, Map.of("stripe-signature", "t=" + t + ", v1=" + v1)).status())
                .isEqualTo(SignatureStatus.VALID);

        long future = t + 600;
        String later = hex(mac(future + "." + new String(BODY, StandardCharsets.UTF_8)));
        assertThat(check(SignatureScheme.STRIPE, SECRET, null, Map.of("stripe-signature", "t=" + future + ",v1=" + later))
                        .status())
                .isEqualTo(SignatureStatus.INVALID);
        assertThat(check(SignatureScheme.STRIPE, SECRET, null, Map.of("stripe-signature", "t=soon,v1=" + v1)).detail())
                .contains("t=");
    }

    @Test
    void aPrefixOfTheMacIsNotEnough() {
        String full = hex(mac(new String(BODY, StandardCharsets.UTF_8)));
        assertThat(check(SignatureScheme.GITHUB, SECRET, null, Map.of("x-hub-signature-256", "sha256=" + full.substring(0, 32)))
                        .status())
                .isEqualTo(SignatureStatus.INVALID);
        assertThat(check(SignatureScheme.HMAC, SECRET, "X-Sig", Map.of("x-sig", full.substring(0, 62))).status())
                .isEqualTo(SignatureStatus.INVALID);
        assertThat(check(SignatureScheme.HMAC, SECRET, "X-Sig", Map.of("x-sig", full + "00")).status())
                .isEqualTo(SignatureStatus.INVALID);
    }

    @Test
    void standardWebhooksIgnoresOtherVersionsAndBadTimestamps() {
        String secret = "whsec_" + Base64.getEncoder().encodeToString("k3y".getBytes(StandardCharsets.UTF_8));
        long t = NOW.getEpochSecond();
        String sig = SignatureVerifier.signStandard(secret, "msg_1", t, BODY);
        String asV2 = "v2," + sig.substring(3);
        Map<String, String> wrongVersion =
                Map.of("webhook-id", "msg_1", "webhook-timestamp", String.valueOf(t), "webhook-signature", asV2);
        assertThat(check(SignatureScheme.STANDARD, secret, null, wrongVersion).status()).isEqualTo(SignatureStatus.INVALID);

        Map<String, String> badTs = Map.of("webhook-id", "msg_1", "webhook-timestamp", "yesterday", "webhook-signature", sig);
        assertThat(check(SignatureScheme.STANDARD, secret, null, badTs).detail()).contains("isn't a number");

        // A secret without the whsec_ prefix is taken as the base64 key itself.
        String bare = secret.substring(6);
        Map<String, String> ok = Map.of("webhook-id", "msg_1", "webhook-timestamp", String.valueOf(t), "webhook-signature", sig);
        assertThat(check(SignatureScheme.STANDARD, bare, null, ok).status()).isEqualTo(SignatureStatus.VALID);
        assertThat(check(SignatureScheme.STANDARD, secret, null, Map.of()).status()).isEqualTo(SignatureStatus.MISSING);
    }

    @Test
    void garbageHeadersNeverThrow() {
        String[] junk = {"", " ", "=", ",,,", "t=,v1=", "v1,", "sha256=", "sha256=" + "z".repeat(64), "\u0000", "t=99999999999999999999,v1=00"};
        for (SignatureScheme scheme : SignatureScheme.values()) {
            for (String value : junk) {
                Map<String, String> h = Map.of(
                        "x-hub-signature-256", value,
                        "stripe-signature", value,
                        "webhook-id", value,
                        "webhook-timestamp", value,
                        "webhook-signature", value,
                        "x-sig", value);
                SignatureResult r = check(scheme, "whsec_" + Base64.getEncoder().encodeToString(new byte[] {1}), "X-Sig", h);
                assertThat(r.status()).as(scheme + " " + value).isIn(SignatureStatus.INVALID, SignatureStatus.UNCHECKED);
            }
        }
    }
}
