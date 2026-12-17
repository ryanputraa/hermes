package io.github.ryanputraa.hermes;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

class ShutdownIT {

    @Test
    void anOpenLiveStreamDoesNotHoldUpShutdown() throws Exception {
        // Passed as arguments: default properties would lose to application.yml, which sets port 8080.
        ConfigurableApplicationContext context = new SpringApplicationBuilder(HermesApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:hermes-shutdown;DB_CLOSE_DELAY=-1",
                "--spring.lifecycle.timeout-per-shutdown-phase=20s");
        int port = ((WebServerApplicationContext) context).getWebServer().getPort();
        HttpClient http = HttpClient.newHttpClient();
        String base = "http://127.0.0.1:" + port;

        HttpResponse<String> created = http.send(HttpRequest.newBuilder(URI.create(base + "/api/inboxes"))
                        .header("Authorization", "Bearer test-token")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"s\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        String id = created.body().replaceAll("^\\{\"id\":(\\d+),.*", "$1");
        HttpResponse<InputStream> stream = http.send(
                HttpRequest.newBuilder(URI.create(base + "/api/inboxes/" + id + "/stream?token=test-token")).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        assertThat(stream.statusCode()).isEqualTo(200);

        long start = System.nanoTime();
        context.close();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
        // The stream ended cleanly instead of being cut when the server went away.
        assertThat(stream.body().readAllBytes()).asString().contains("event:ready");
    }
}
