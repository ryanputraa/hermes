package io.github.ryanputraa.hermes.demo;

import io.github.ryanputraa.hermes.capture.CapturedRequest;
import io.github.ryanputraa.hermes.capture.CapturedRequestRepository;
import io.github.ryanputraa.hermes.capture.Header;
import io.github.ryanputraa.hermes.capture.HeaderCodec;
import io.github.ryanputraa.hermes.forward.Delivery;
import io.github.ryanputraa.hermes.forward.DeliveryRepository;
import io.github.ryanputraa.hermes.forward.Forwarder;
import io.github.ryanputraa.hermes.inbox.Inbox;
import io.github.ryanputraa.hermes.inbox.InboxRepository;
import io.github.ryanputraa.hermes.inbox.SignatureScheme;
import io.github.ryanputraa.hermes.signature.SignatureResult;
import io.github.ryanputraa.hermes.signature.SignatureVerifier;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Fills an empty database with a few inboxes and requests that look like the real thing, for trying the UI and
 * taking screenshots. Signatures are computed with the inbox secrets and checked by the same code that checks live
 * requests, so the verdicts shown are honest. Runs only with the {@code demo} profile.
 */
@Component
@Profile("demo")
public class DemoData implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoData.class);

    static final String GITHUB_SECRET = "gh-demo-secret";
    static final String STRIPE_SECRET = "whsec_demo4eC39HqLyjWDarjtT1zdp7dc";
    static final String STANDARD_SECRET =
            "whsec_" + Base64.getEncoder().encodeToString("demo-standard-webhooks-key".getBytes(StandardCharsets.UTF_8));

    /** A 4x4 PNG, so the binary view has something real to show. */
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAQAAAAECAIAAAAmkwkpAAAAKUlEQVR4nA3HMQEAAAzCMIQhDGEVUVlbviSxcZGY1NZV+pmdm+yDxSF4F/IXwWmvaVAAAAAASUVORK5CYII=");

    private final InboxRepository inboxes;
    private final CapturedRequestRepository requests;
    private final DeliveryRepository deliveries;
    private final Clock clock;

    public DemoData(
            InboxRepository inboxes, CapturedRequestRepository requests, DeliveryRepository deliveries, Clock clock) {
        this.inboxes = inboxes;
        this.requests = requests;
        this.deliveries = deliveries;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (inboxes.count() > 0) {
            log.info("Demo data skipped: the database already has inboxes");
            return;
        }
        Instant now = clock.instant();
        uploads(now);
        stripe(now);
        resend(now);
        github(now);
        log.info("Demo data loaded: {} inboxes, {} requests", inboxes.count(), requests.count());
    }

    private void github(Instant now) {
        Inbox inbox = inbox("github-app", "GitHub app", now.minus(Duration.ofDays(3)));
        inbox.setSignatureScheme(SignatureScheme.GITHUB);
        inbox.setSignatureSecret(GITHUB_SECRET);
        inbox.setForwardUrl("http://localhost:3000/webhooks");
        inbox.setForwardEnabled(true);
        inboxes.save(inbox);

        String repo = "\"repository\":{\"id\":812734651,\"full_name\":\"ryanputraa/hermes\",\"private\":false,"
                + "\"html_url\":\"https://github.com/ryanputraa/hermes\",\"default_branch\":\"main\"}";
        String sender = "\"sender\":{\"login\":\"ryanputraa\",\"id\":48102391,\"type\":\"User\"}";

        CapturedRequest ping = github(inbox, now.minus(Duration.ofHours(26)), "ping", "/github",
                "{\"zen\":\"Design for failure.\",\"hook_id\":512349876,\"hook\":{\"type\":\"Repository\",\"active\":true,"
                        + "\"events\":[\"push\",\"pull_request\",\"issues\"],\"config\":{\"content_type\":\"json\","
                        + "\"insecure_ssl\":\"0\",\"url\":\"https://hermes.example.com/h/github-app/github\"}}," + repo + ","
                        + sender + "}", true);
        forward(ping, now.minus(Duration.ofHours(26)), 200, null, 41, "{\"received\":true}");

        CapturedRequest issue = github(inbox, now.minus(Duration.ofMinutes(47)), "issues", "/github",
                "{\"action\":\"opened\",\"issue\":{\"number\":42,\"title\":\"Replay button should keep the query string\","
                        + "\"state\":\"open\",\"user\":{\"login\":\"dewi-s\"},\"labels\":[{\"name\":\"bug\"}],"
                        + "\"body\":\"Steps: send a request with ?a=1, press replay, the target gets no query.\"},"
                        + repo + "," + sender + "}", true);
        Instant t = now.minus(Duration.ofMinutes(47));
        forward(issue, t, null, "Connection refused", 3, null);
        forward(issue, t.plusSeconds(2), null, "Connection refused", 2, null);
        forward(issue, t.plusSeconds(6), null, "Connection refused", 2, null);

        CapturedRequest forged = github(inbox, now.minus(Duration.ofMinutes(31)), "push", "/github",
                "{\"ref\":\"refs/heads/main\",\"before\":\"0000000000000000000000000000000000000000\","
                        + "\"after\":\"deadbeefdeadbeefdeadbeefdeadbeefdeadbeef\",\"commits\":[]," + repo + "}", false);
        forward(forged, now.minus(Duration.ofMinutes(31)), 401, null, 12, "{\"error\":\"bad signature\"}");

        CapturedRequest pr = github(inbox, now.minus(Duration.ofMinutes(9)), "pull_request", "/github",
                "{\"action\":\"opened\",\"number\":43,\"pull_request\":{\"title\":\"Keep the query string on replay\","
                        + "\"head\":{\"ref\":\"fix/replay-query\",\"sha\":\"9f2c4e1b7a0d3c5e8f6a1b2c3d4e5f6a7b8c9d0e\"},"
                        + "\"base\":{\"ref\":\"main\"},\"draft\":false,\"additions\":18,\"deletions\":3,"
                        + "\"changed_files\":2,\"user\":{\"login\":\"dewi-s\"}}," + repo + "," + sender + "}", true);
        Instant p = now.minus(Duration.ofMinutes(9));
        forward(pr, p, 502, null, 120, "<html><body><h1>502 Bad Gateway</h1></body></html>");
        forward(pr, p.plusSeconds(2), 200, null, 38, "{\"received\":true}");

        CapturedRequest push = github(inbox, now.minus(Duration.ofSeconds(40)), "push", "/github",
                "{\"ref\":\"refs/heads/main\",\"before\":\"6dcb09b5b57875f334f61aebed695e2e4193db5e\","
                        + "\"after\":\"9f2c4e1b7a0d3c5e8f6a1b2c3d4e5f6a7b8c9d0e\",\"created\":false,\"forced\":false,"
                        + "\"pusher\":{\"name\":\"ryanputraa\"},\"head_commit\":{\"id\":\"9f2c4e1b7a0d3c5e8f6a1b2c3d4e5f6a7b8c9d0e\","
                        + "\"message\":\"Keep the query string on replay\\n\\nFixes #42\","
                        + "\"timestamp\":\"2026-12-16T09:12:44+07:00\",\"author\":{\"name\":\"Ryan Budianto\"},"
                        + "\"added\":[],\"removed\":[],\"modified\":[\"backend/src/main/java/io/github/ryanputraa/hermes/forward/Targets.java\","
                        + "\"backend/src/test/java/io/github/ryanputraa/hermes/forward/TargetsTest.java\"]}," + repo + ","
                        + sender + "}", true);
        forward(push, now.minus(Duration.ofSeconds(40)), 200, null, 27, "{\"received\":true}");
    }

    private CapturedRequest github(Inbox inbox, Instant at, String event, String path, String json, boolean signed) {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        byte[] mac = SignatureVerifier.hmacSha256(
                (signed ? GITHUB_SECRET : "an-old-secret").getBytes(StandardCharsets.UTF_8), body);
        String sig = "sha256=" + HexFormat.of().formatHex(mac);
        List<Header> headers = List.of(
                new Header("Host", "hermes.example.com"),
                new Header("User-Agent", "GitHub-Hookshot/7c6ad4e"),
                new Header("Content-Length", String.valueOf(body.length)),
                new Header("Accept", "*/*"),
                new Header("Content-Type", "application/json"),
                new Header("X-GitHub-Delivery", uuid(at)),
                new Header("X-GitHub-Event", event),
                new Header("X-GitHub-Hook-ID", "512349876"),
                new Header("X-GitHub-Hook-Installation-Target-ID", "812734651"),
                new Header("X-GitHub-Hook-Installation-Target-Type", "repository"),
                new Header("X-Hub-Signature", "sha1=" + "0".repeat(40)),
                new Header("X-Hub-Signature-256", sig));
        return save(inbox, "POST", path, null, headers, "application/json", body, "140.82.115.54", at);
    }

    private void stripe(Instant now) {
        Inbox inbox = inbox("stripe-billing", "Stripe billing", now.minus(Duration.ofDays(2)));
        inbox.setSignatureScheme(SignatureScheme.STRIPE);
        inbox.setSignatureSecret(STRIPE_SECRET);
        inbox.setForwardUrl("https://staging.example.com/billing/stripe");
        inbox.setForwardEnabled(false);
        inbox.setMaxRequests(200);
        inboxes.save(inbox);

        CapturedRequest paid = stripe(inbox, now.minus(Duration.ofHours(5)), now.minus(Duration.ofHours(5)),
                "{\"id\":\"evt_1QkT8nLpZ4xY2mVb\",\"object\":\"event\",\"api_version\":\"2024-06-20\","
                        + "\"created\":" + now.minus(Duration.ofHours(5)).getEpochSecond() + ",\"type\":\"invoice.paid\","
                        + "\"livemode\":false,\"data\":{\"object\":{\"id\":\"in_1QkT8mLpZ4xY2mVbq0aH3k9f\",\"object\":\"invoice\","
                        + "\"amount_paid\":4900,\"currency\":\"usd\",\"customer\":\"cus_R3x9Kd2LmQ7v\","
                        + "\"customer_email\":\"billing@acme.example\",\"status\":\"paid\",\"lines\":{\"data\":[{"
                        + "\"description\":\"Team plan (monthly)\",\"amount\":4900}]}}}}");
        replay(paid, now.minus(Duration.ofHours(4)), "https://staging.example.com/billing/stripe", 200, 312,
                "{\"ok\":true,\"invoice\":\"in_1QkT8mLpZ4xY2mVbq0aH3k9f\"}");

        stripe(inbox, now.minus(Duration.ofMinutes(18)), now.minus(Duration.ofMinutes(18)),
                "{\"id\":\"evt_1QkZ2aLpZ4xY2mVb\",\"object\":\"event\",\"api_version\":\"2024-06-20\","
                        + "\"type\":\"customer.subscription.updated\",\"livemode\":false,\"data\":{\"object\":{"
                        + "\"id\":\"sub_1QkZ29LpZ4xY2mVb\",\"status\":\"active\",\"cancel_at_period_end\":true,"
                        + "\"items\":{\"data\":[{\"price\":{\"id\":\"price_team_monthly\",\"unit_amount\":4900}}]}},"
                        + "\"previous_attributes\":{\"cancel_at_period_end\":false}}}");

        // Signed correctly, but replayed by hand twenty minutes later: outside Stripe's five-minute window.
        stripe(inbox, now.minus(Duration.ofMinutes(6)), now.minus(Duration.ofMinutes(26)),
                "{\"id\":\"evt_1QkY7cLpZ4xY2mVb\",\"object\":\"event\",\"type\":\"checkout.session.completed\","
                        + "\"livemode\":false,\"data\":{\"object\":{\"id\":\"cs_test_a1B2c3D4\",\"amount_total\":4900,"
                        + "\"currency\":\"usd\",\"payment_status\":\"paid\",\"mode\":\"subscription\"}}}");
    }

    private CapturedRequest stripe(Inbox inbox, Instant at, Instant signedAt, String json) {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        long t = signedAt.getEpochSecond();
        byte[] signed = (t + "." + json).getBytes(StandardCharsets.UTF_8);
        String v1 = HexFormat.of().formatHex(SignatureVerifier.hmacSha256(STRIPE_SECRET.getBytes(StandardCharsets.UTF_8), signed));
        List<Header> headers = List.of(
                new Header("Host", "hermes.example.com"),
                new Header("User-Agent", "Stripe/1.0 (+https://stripe.com/docs/webhooks)"),
                new Header("Content-Length", String.valueOf(body.length)),
                new Header("Accept", "*/*; q=0.5, application/xml"),
                new Header("Cache-Control", "no-cache"),
                new Header("Content-Type", "application/json; charset=utf-8"),
                new Header("Stripe-Signature", "t=" + t + ",v1=" + v1));
        return save(inbox, "POST", "", null, headers, "application/json; charset=utf-8", body, "54.187.174.169", at);
    }

    private void resend(Instant now) {
        Inbox inbox = inbox("email-events", "Email events", now.minus(Duration.ofDays(1)));
        inbox.setSignatureScheme(SignatureScheme.STANDARD);
        inbox.setSignatureSecret(STANDARD_SECRET);
        inbox.setResponseStatus(204);
        inbox.setResponseBody("");
        inboxes.save(inbox);

        standard(inbox, now.minus(Duration.ofMinutes(55)), "msg_2pKx8Vb1Zq",
                "{\"type\":\"email.delivered\",\"created_at\":\"2026-12-16T08:21:09.114Z\",\"data\":{"
                        + "\"email_id\":\"4ef9a417-02e9-4d39-ad75-9611e0fcc33c\",\"to\":[\"dewi@acme.example\"],"
                        + "\"subject\":\"Your invoice for December\"}}");
        standard(inbox, now.minus(Duration.ofMinutes(12)), "msg_2pKy1Rc7Wd",
                "{\"type\":\"email.bounced\",\"created_at\":\"2026-12-16T09:04:51.870Z\",\"data\":{"
                        + "\"email_id\":\"b1c4b3a0-7d52-4f0e-9a47-3c1e2f5d6a7b\",\"to\":[\"old-address@acme.example\"],"
                        + "\"bounce\":{\"type\":\"Permanent\",\"message\":\"mailbox does not exist\"}}}");
    }

    private void standard(Inbox inbox, Instant at, String id, String json) {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        long t = at.getEpochSecond();
        List<Header> headers = List.of(
                new Header("Host", "hermes.example.com"),
                new Header("User-Agent", "Svix-Webhooks/1.42.0"),
                new Header("Content-Type", "application/json"),
                new Header("webhook-id", id),
                new Header("webhook-timestamp", String.valueOf(t)),
                new Header("webhook-signature", SignatureVerifier.signStandard(STANDARD_SECRET, id, t, body)));
        save(inbox, "POST", "/events", null, headers, "application/json", body, "44.228.126.217", at);
    }

    private void uploads(Instant now) {
        Inbox inbox = inbox("form-tests", "Form and upload tests", now.minus(Duration.ofDays(5)));
        inbox.setResponseStatus(202);
        inbox.setResponseContentType("text/plain");
        inbox.setResponseBody("accepted");
        inboxes.save(inbox);

        String boundary = "----hermesDemoBoundary7MA4YWxkTrZu0gW";
        byte[] head = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"note\"\r\n\r\nscan of the receipt\r\n--"
                        + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"receipt.png\"\r\n"
                        + "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] multipart = new byte[head.length + PNG.length + tail.length];
        System.arraycopy(head, 0, multipart, 0, head.length);
        System.arraycopy(PNG, 0, multipart, head.length, PNG.length);
        System.arraycopy(tail, 0, multipart, head.length + PNG.length, tail.length);
        String type = "multipart/form-data; boundary=" + boundary;
        save(inbox, "POST", "/upload", null, List.of(
                        new Header("Host", "hermes.example.com"),
                        new Header("User-Agent", "curl/8.11.1"),
                        new Header("Accept", "*/*"),
                        new Header("Content-Length", String.valueOf(multipart.length)),
                        new Header("Content-Type", type)),
                type, multipart, "203.0.113.24", now.minus(Duration.ofHours(30)));

        String form = "name=Dewi+Setiawan&email=dewi%40acme.example&plan=team&seats=5";
        save(inbox, "PUT", "/signup", "source=landing&ab=b", List.of(
                        new Header("Host", "hermes.example.com"),
                        new Header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0"),
                        new Header("Content-Type", "application/x-www-form-urlencoded"),
                        new Header("Origin", "https://acme.example")),
                "application/x-www-form-urlencoded", form.getBytes(StandardCharsets.UTF_8), "198.51.100.7",
                now.minus(Duration.ofHours(2)));

        save(inbox, "GET", "/health", "probe=uptime", List.of(
                        new Header("Host", "hermes.example.com"),
                        new Header("User-Agent", "pantau/0.1"),
                        new Header("Accept", "*/*")),
                null, new byte[0], "198.51.100.12", now.minus(Duration.ofMinutes(3)));
    }

    private Inbox inbox(String slug, String name, Instant createdAt) {
        return new Inbox(slug, name, createdAt);
    }

    private CapturedRequest save(Inbox inbox, String method, String path, String query, List<Header> headers,
            String contentType, byte[] body, String remoteAddr, Instant at) {
        CapturedRequest r = new CapturedRequest(inbox, method, path, query, HeaderCodec.write(headers), contentType,
                body, body.length, false, remoteAddr, at);
        SignatureResult check = SignatureVerifier.verify(inbox.getSignatureScheme(), inbox.getSignatureSecret(),
                inbox.getSignatureHeader(), name -> HeaderCodec.first(headers, name), body, at);
        r.setSignature(check.status(), check.detail());
        return requests.save(r);
    }

    private void forward(CapturedRequest r, Instant at, Integer status, String error, long ms, String reply) {
        attempt(r, Delivery.Kind.FORWARD, r.getInbox().getForwardUrl() + r.getPath(), at, status, error, ms, reply);
    }

    private void replay(CapturedRequest r, Instant at, String target, Integer status, long ms, String reply) {
        attempt(r, Delivery.Kind.REPLAY, target, at, status, null, ms, reply);
    }

    private void attempt(CapturedRequest r, Delivery.Kind kind, String target, Instant at, Integer status, String error,
            long ms, String reply) {
        List<Delivery> before = new ArrayList<>(deliveries.findByRequestIdOrderByIdAsc(r.getId()));
        int attempt = before.isEmpty() || before.getLast().getKind() != kind ? 1 : before.getLast().getAttempt() + 1;
        deliveries.save(new Delivery(r.getId(), kind, target, attempt, new Forwarder.Attempt(status, error, ms, reply), at));
    }

    private static String uuid(Instant at) {
        String hex = HexFormat.of().formatHex(SignatureVerifier.hmacSha256(new byte[] {7}, Long.toString(at.toEpochMilli()).getBytes()));
        return hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16) + "-" + hex.substring(16, 20)
                + "-" + hex.substring(20, 32);
    }
}
