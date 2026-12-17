package io.github.ryanputraa.hermes;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ryanputraa.hermes.capture.CapturedRequestRepository;
import io.github.ryanputraa.hermes.forward.DeliveryRepository;
import io.github.ryanputraa.hermes.inbox.InboxRepository;
import io.github.ryanputraa.hermes.support.TestBeans;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** Runs against real Tomcat, which MockMvc skips: raw multipart bodies and the live stream. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "hermes.max-body-size=1MB")
@Import(TestBeans.class)
class EndToEndIT {

    @LocalServerPort int port;
    @Autowired InboxRepository inboxes;
    @Autowired CapturedRequestRepository requests;
    @Autowired DeliveryRepository deliveries;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @BeforeEach
    void clean() {
        deliveries.deleteAll();
        requests.deleteAll();
        inboxes.deleteAll();
    }

    private String url(String path) {
        return "http://127.0.0.1:" + port + path;
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private long createInbox(String slug) throws Exception {
        HttpResponse<String> created = send(HttpRequest.newBuilder(URI.create(url("/api/inboxes")))
                .header("Authorization", "Bearer test-token")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"e2e\",\"slug\":\"" + slug + "\"}"))
                .build());
        assertThat(created.statusCode()).isEqualTo(201);
        return inboxes.findBySlug(slug).orElseThrow().getId();
    }

    @Test
    void multipartBodiesArriveUntouched() throws Exception {
        createInbox("multi-part");
        String boundary = "XyZ";
        String body = "--XyZ\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.txt\"\r\n\r\nhello\r\n--XyZ--\r\n";
        HttpResponse<String> response = send(HttpRequest.newBuilder(URI.create(url("/h/multi-part/upload")))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(new String(requests.findAll().getFirst().getBody(), StandardCharsets.UTF_8)).isEqualTo(body);
    }

    @Test
    void liveStreamPushesNewRequests() throws Exception {
        long inbox = createInbox("live-feed");
        HttpResponse<java.io.InputStream> stream = http.send(
                HttpRequest.newBuilder(URI.create(url("/api/inboxes/" + inbox + "/stream?token=test-token")))
                        .header("Accept", "text/event-stream")
                        .build(),
                HttpResponse.BodyHandlers.ofInputStream());
        assertThat(stream.statusCode()).isEqualTo(200);

        BufferedReader lines = new BufferedReader(new InputStreamReader(stream.body(), StandardCharsets.UTF_8));
        CompletableFuture<String> event = CompletableFuture.supplyAsync(() -> {
            try {
                String line;
                while ((line = lines.readLine()) != null) {
                    if (line.startsWith("data:") && line.contains("\"method\"")) return line;
                }
                return null;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        // Give the subscription a moment, then send something to the inbox.
        Thread.sleep(200);
        send(HttpRequest.newBuilder(URI.create(url("/h/live-feed/x")))
                .method("PATCH", HttpRequest.BodyPublishers.ofString("hi"))
                .build());

        String data = event.get(10, TimeUnit.SECONDS);
        assertThat(data).contains("\"method\":\"PATCH\"").contains("\"path\":\"/x\"");
        stream.body().close();
    }

    @Test
    void streamWithoutTokenIsRefused() throws Exception {
        long inbox = createInbox("no-token");
        HttpResponse<String> response =
                send(HttpRequest.newBuilder(URI.create(url("/api/inboxes/" + inbox + "/stream"))).build());
        assertThat(response.statusCode()).isEqualTo(401);
        HttpResponse<String> query = send(HttpRequest.newBuilder(URI.create(url("/api/inboxes?token=test-token"))).build());
        assertThat(query.statusCode()).isEqualTo(401);
    }

    @Test
    void encodedOrParameterisedAdminPathsStillNeedTheToken() throws Exception {
        // Tomcat and Spring decode these to /api/inboxes; the token check has to see them the same way.
        for (String path : new String[] {"/%61pi/inboxes", "/api;x=1/inboxes", "/api/inboxes;x=1", "/api/%69nboxes"}) {
            HttpResponse<String> list = send(HttpRequest.newBuilder(URI.create(url(path))).build());
            assertThat(list.statusCode()).as("GET " + path).isEqualTo(401);
            HttpResponse<String> create = send(HttpRequest.newBuilder(URI.create(url(path)))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"sneaky\"}"))
                    .build());
            assertThat(create.statusCode()).as("POST " + path).isEqualTo(401);
        }
        assertThat(inboxes.count()).isZero();
    }

    @Test
    void anInboxThatForwardsToItselfStopsAfterAFewHops() throws Exception {
        HttpResponse<String> created = send(HttpRequest.newBuilder(URI.create(url("/api/inboxes")))
                .header("Authorization", "Bearer test-token")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"loop\",\"slug\":\"self-loop\","
                        + "\"forwardEnabled\":true,\"forwardUrl\":\"" + url("/h/self-loop") + "\"}"))
                .build());
        assertThat(created.statusCode()).isEqualTo(201);

        send(HttpRequest.newBuilder(URI.create(url("/h/self-loop"))).POST(HttpRequest.BodyPublishers.ofString("go")).build());

        // The first request and five forwarded copies; the last copy is stored but not sent again.
        io.github.ryanputraa.hermes.support.Wait.until(() -> requests.count() == 6);
        Thread.sleep(500);
        assertThat(requests.count()).isEqualTo(6);
        assertThat(deliveries.findAll()).anySatisfy(d -> assertThat(d.getError()).contains("loop"));
    }
}
