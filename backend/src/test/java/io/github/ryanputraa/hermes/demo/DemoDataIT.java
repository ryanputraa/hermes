package io.github.ryanputraa.hermes.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.ryanputraa.hermes.capture.CapturedRequest;
import io.github.ryanputraa.hermes.signature.SignatureStatus;
import io.github.ryanputraa.hermes.support.IntegrationTest;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class DemoDataIT extends IntegrationTest {

    @Test
    void loadsInboxesWhoseSignaturesCheckOutAsDescribed() throws Exception {
        DemoData demo = new DemoData(inboxes, requests, deliveries, clock);
        demo.run(null);

        assertThat(inboxes.findAll()).extracting(i -> i.getSlug())
                .containsExactlyInAnyOrder("github-app", "stripe-billing", "email-events", "form-tests");
        Map<SignatureStatus, Long> verdicts = requests.findAll().stream()
                .collect(Collectors.groupingBy(CapturedRequest::getSignatureStatus, Collectors.counting()));
        // One forged GitHub push and one stale Stripe event; everything signed is otherwise valid.
        assertThat(verdicts).containsEntry(SignatureStatus.INVALID, 2L).containsEntry(SignatureStatus.VALID, 8L)
                .containsEntry(SignatureStatus.UNCHECKED, 3L);
        assertThat(deliveries.count()).isEqualTo(9);

        // The data reads back through the API like captured requests do.
        long upload = requests.findAll().stream().filter(r -> r.getPath().equals("/upload")).findFirst().orElseThrow().getId();
        JsonNode d = json.readTree(mvc.perform(admin(get("/api/requests/" + upload))).andReturn().getResponse().getContentAsString());
        assertThat(d.get("body").get("encoding").asText()).isEqualTo("base64");

        // A second start leaves an existing database alone.
        demo.run(null);
        assertThat(inboxes.count()).isEqualTo(4);
    }
}
