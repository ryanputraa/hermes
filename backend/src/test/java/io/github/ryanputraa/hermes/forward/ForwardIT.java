package io.github.ryanputraa.hermes.forward;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryanputraa.hermes.capture.CapturedRequest;
import io.github.ryanputraa.hermes.support.FakeTarget;
import io.github.ryanputraa.hermes.support.IntegrationTest;
import io.github.ryanputraa.hermes.support.Wait;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class ForwardIT extends IntegrationTest {

    private long latestId() {
        return requests.findAll().stream().mapToLong(CapturedRequest::getId).max().orElseThrow();
    }

    @Test
    void forwardsMethodPathQueryHeadersAndBody() throws Exception {
        try (FakeTarget target = new FakeTarget()) {
            createInbox("{\"name\":\"A\",\"slug\":\"fwd-a\",\"forwardEnabled\":true,\"forwardUrl\":\""
                    + target.url("/local/") + "\"}");

            mvc.perform(post("/h/fwd-a/stripe/events?live=0")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header("Stripe-Signature", "t=1,v1=ab")
                            .content("{\"type\":\"invoice.paid\"}"))
                    .andExpect(status().isOk());

            Wait.until(() -> deliveries.count() == 1);
            FakeTarget.Received got = target.received.getFirst();
            assertThat(got.method()).isEqualTo("POST");
            assertThat(got.uri()).isEqualTo("/local/stripe/events?live=0");
            assertThat(got.header("Stripe-Signature")).isEqualTo("t=1,v1=ab");
            assertThat(got.header("Content-Type")).startsWith("application/json");
            assertThat(got.header("X-Hermes-Request-Id")).isEqualTo(String.valueOf(latestId()));
            assertThat(new String(got.body(), StandardCharsets.UTF_8)).isEqualTo("{\"type\":\"invoice.paid\"}");

            Delivery d = deliveries.findAll().getFirst();
            assertThat(d.getKind()).isEqualTo(Delivery.Kind.FORWARD);
            assertThat(d.getStatusCode()).isEqualTo(200);
            assertThat(d.getResponseSnippet()).isEqualTo("got it 1");
        }
    }

    @Test
    void retriesServerErrorsUntilOneWorks() throws Exception {
        try (FakeTarget target = new FakeTarget(503, 500, 200)) {
            createInbox("{\"name\":\"A\",\"slug\":\"fwd-retry\",\"forwardEnabled\":true,\"forwardUrl\":\""
                    + target.url("/") + "\"}");
            mvc.perform(post("/h/fwd-retry").content("x"));

            Wait.until(() -> deliveries.count() == 3);
            assertThat(deliveries.findByRequestIdOrderByIdAsc(latestId()))
                    .extracting(Delivery::getAttempt, Delivery::getStatusCode)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple(1, 503),
                            org.assertj.core.groups.Tuple.tuple(2, 500),
                            org.assertj.core.groups.Tuple.tuple(3, 200));
        }
    }

    @Test
    void doesNotRetryAClientError() throws Exception {
        try (FakeTarget target = new FakeTarget(400, 200)) {
            createInbox("{\"name\":\"A\",\"slug\":\"fwd-400\",\"forwardEnabled\":true,\"forwardUrl\":\""
                    + target.url("/") + "\"}");
            mvc.perform(post("/h/fwd-400").content("x"));
            Wait.until(() -> deliveries.count() == 1);
            Thread.sleep(200);
            assertThat(deliveries.count()).isEqualTo(1);
            assertThat(target.received).hasSize(1);
        }
    }

    @Test
    void recordsNetworkErrors() throws Exception {
        int closedPort;
        try (ServerSocket s = new ServerSocket(0)) {
            closedPort = s.getLocalPort();
        }
        createInbox("{\"name\":\"A\",\"slug\":\"fwd-down\",\"forwardEnabled\":true,\"forwardUrl\":\"http://127.0.0.1:"
                + closedPort + "/\"}");
        mvc.perform(post("/h/fwd-down").content("x"));
        Wait.until(() -> deliveries.count() == 3);
        assertThat(deliveries.findAll()).allSatisfy(d -> {
            assertThat(d.getStatusCode()).isNull();
            assertThat(d.getError()).isNotBlank();
        });
    }

    @Test
    void aLongQueryStillHasItsTriesLogged() throws Exception {
        try (FakeTarget target = new FakeTarget(503, 200)) {
            createInbox("{\"name\":\"A\",\"slug\":\"long-query\",\"forwardEnabled\":true,\"forwardUrl\":\""
                    + target.url("/") + "\"}");
            // Well inside the 8,192 characters a capture takes, but longer than a delivery's target column.
            String query = "q=" + "x".repeat(5000);

            mvc.perform(post("/h/long-query/events?" + query).content("x")).andExpect(status().isOk());
            Wait.until(() -> deliveries.count() == 2);
            assertThat(target.received).hasSize(2);
            assertThat(target.received.getLast().uri()).isEqualTo("/events?" + query);
            assertThat(deliveries.findByRequestIdOrderByIdAsc(latestId()))
                    .extracting(Delivery::getStatusCode)
                    .containsExactly(503, 200);
            assertThat(deliveries.findAll()).allSatisfy(d -> assertThat(d.getTarget()).startsWith(target.url("/events?q=xxx")));

            // A request that isn't sent on is still answered, and says why.
            mvc.perform(post("/h/long-query?" + query).header("X-Hermes-Hops", "5").content("x"))
                    .andExpect(status().isOk());
            assertThat(deliveries.findByRequestIdOrderByIdAsc(latestId()))
                    .singleElement()
                    .satisfies(d -> assertThat(d.getError()).contains("loop"));
        }
    }

    @Test
    void forwardingOffMeansNothingIsSent() throws Exception {
        try (FakeTarget target = new FakeTarget()) {
            createInbox("{\"name\":\"A\",\"slug\":\"fwd-off\",\"forwardUrl\":\"" + target.url("/") + "\"}");
            mvc.perform(post("/h/fwd-off").content("x"));
            Thread.sleep(200);
            assertThat(target.received).isEmpty();
        }
    }

    @Test
    void replayToAnExplicitUrlAndToTheInboxDefault() throws Exception {
        try (FakeTarget target = new FakeTarget(201, 418)) {
            createInbox("{\"name\":\"A\",\"slug\":\"replay-me\",\"forwardUrl\":\"" + target.url("/base") + "\"}");
            mvc.perform(post("/h/replay-me/sub?q=1").content("payload"));
            long id = latestId();

            mvc.perform(admin(post("/api/requests/" + id + "/replay"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"url\":\"" + target.url("/exact?z=9") + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.statusCode").value(201))
                    .andExpect(jsonPath("$.kind").value("REPLAY"))
                    .andExpect(jsonPath("$.ok").value(true));

            mvc.perform(admin(post("/api/requests/" + id + "/replay")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.statusCode").value(418))
                    .andExpect(jsonPath("$.ok").value(false));

            assertThat(target.received).extracting(FakeTarget.Received::uri).containsExactly("/exact?z=9", "/base/sub?q=1");
            mvc.perform(admin(get("/api/requests/" + id))).andExpect(jsonPath("$.deliveries.length()").value(2));
        }
    }

    @Test
    void replayNeedsSomewhereToGo() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"no-target\"}");
        mvc.perform(post("/h/no-target").content("x"));
        long id = latestId();
        mvc.perform(admin(post("/api/requests/" + id + "/replay")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.url").exists());
        mvc.perform(admin(post("/api/requests/" + id + "/replay"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"gopher://x\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aRequestThatLooksLikeALoopIsStoredButNotForwarded() throws Exception {
        try (FakeTarget target = new FakeTarget()) {
            createInbox("{\"name\":\"A\",\"slug\":\"loopy\",\"forwardEnabled\":true,\"forwardUrl\":\""
                    + target.url("/") + "\"}");
            mvc.perform(post("/h/loopy").header("X-Hermes-Hops", "5").content("x")).andExpect(status().isOk());
            Delivery d = deliveries.findByRequestIdOrderByIdAsc(latestId()).getFirst();
            assertThat(d.getStatusCode()).isNull();
            assertThat(d.getError()).contains("loop");

            mvc.perform(post("/h/loopy").header("X-Hermes-Hops", "4").content("x")).andExpect(status().isOk());
            Wait.until(() -> target.received.size() == 1);
            assertThat(target.received.getFirst().header("X-Hermes-Hops")).isEqualTo("5");
        }
    }

    @Test
    void aCutBodyIsNeitherForwardedNorReplayed() throws Exception {
        try (FakeTarget target = new FakeTarget()) {
            createInbox("{\"name\":\"A\",\"slug\":\"too-big\",\"forwardEnabled\":true,\"forwardUrl\":\""
                    + target.url("/") + "\"}");
            mvc.perform(post("/h/too-big").content("q".repeat(100))).andExpect(status().isOk());
            long id = latestId();
            assertThat(deliveries.findByRequestIdOrderByIdAsc(id))
                    .singleElement()
                    .satisfies(d -> assertThat(d.getError()).contains("cut"));
            mvc.perform(admin(post("/api/requests/" + id + "/replay")))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("cut")));
            Thread.sleep(100);
            assertThat(target.received).isEmpty();
        }
    }

    @Test
    void theListShowsHowForwardingWent() throws Exception {
        try (FakeTarget target = new FakeTarget(503, 502, 504)) {
            var inbox = createInbox("{\"name\":\"A\",\"slug\":\"fwd-state\",\"forwardEnabled\":true,\"forwardUrl\":\""
                    + target.url("/") + "\"}");
            mvc.perform(post("/h/fwd-state").content("x"));
            Wait.until(() -> deliveries.count() == 3);
            String list = "/api/inboxes/" + inbox.get("id").asLong() + "/requests";
            // The last try is saved a moment before forwarding counts as over.
            Wait.until(() -> {
                try {
                    return mvc.perform(admin(get(list))).andReturn().getResponse().getContentAsString()
                            .contains("\"state\":\"failed\"");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            mvc.perform(admin(get(list)))
                    .andExpect(jsonPath("$[0].forward.state").value("failed"))
                    .andExpect(jsonPath("$[0].forward.tries").value(3))
                    .andExpect(jsonPath("$[0].forward.statusCode").value(504))
                    .andExpect(jsonPath("$[0].forward.kind").value("FORWARD"));

            mvc.perform(admin(post("/api/requests/" + latestId() + "/replay"))).andExpect(status().isOk());
            mvc.perform(admin(get(list)))
                    .andExpect(jsonPath("$[0].forward.state").value("ok"))
                    .andExpect(jsonPath("$[0].forward.kind").value("REPLAY"))
                    .andExpect(jsonPath("$[0].forward.tries").value(1));
        }
    }

    @Test
    void requestsWithoutForwardingHaveNoForwardState() throws Exception {
        var inbox = createInbox("{\"name\":\"A\",\"slug\":\"no-fwd\"}");
        mvc.perform(post("/h/no-fwd").content("x"));
        mvc.perform(admin(get("/api/inboxes/" + inbox.get("id").asLong() + "/requests")))
                .andExpect(jsonPath("$[0].forward").doesNotExist());
    }
}
