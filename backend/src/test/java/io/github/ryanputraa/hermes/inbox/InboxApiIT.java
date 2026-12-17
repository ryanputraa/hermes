package io.github.ryanputraa.hermes.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.ryanputraa.hermes.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class InboxApiIT extends IntegrationTest {

    @Test
    void adminApiNeedsTheToken() throws Exception {
        mvc.perform(get("/api/inboxes")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/inboxes").header("Authorization", "Bearer wrong")).andExpect(status().isUnauthorized());
        mvc.perform(admin(get("/api/inboxes"))).andExpect(status().isOk());
        mvc.perform(admin(get("/api/auth"))).andExpect(jsonPath("$.ok").value(true));
        mvc.perform(get("/api/inboxes").header("Authorization", "bearer test-token")).andExpect(status().isOk());
        mvc.perform(get("/api/inboxes").header("Authorization", "Basic test-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/inboxes?token=test-token")).andExpect(status().isUnauthorized());
    }

    @Test
    void createWithDefaults() throws Exception {
        JsonNode inbox = createInbox("{\"name\":\"GitHub app\"}");
        assertThat(inbox.get("slug").asText()).hasSize(12);
        assertThat(inbox.get("responseStatus").asInt()).isEqualTo(200);
        assertThat(inbox.get("responseBody").asText()).isEqualTo("{\"ok\":true}");
        assertThat(inbox.get("signatureScheme").asText()).isEqualTo("NONE");
        assertThat(inbox.get("maxRequests").asInt()).isEqualTo(500);
        assertThat(inbox.get("forwardEnabled").asBoolean()).isFalse();
    }

    @Test
    void customSlugMustBeFreeAndWellFormed() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"stripe-dev\"}");
        mvc.perform(admin(post("/api/inboxes"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"B\",\"slug\":\"stripe-dev\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.slug").value("already taken"));
        mvc.perform(admin(post("/api/inboxes"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"B\",\"slug\":\"Has Spaces\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.slug").exists());
    }

    @Test
    void settingsThatDontFitTogetherAreRefused() throws Exception {
        mvc.perform(admin(post("/api/inboxes"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A\",\"forwardEnabled\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.forwardUrl").value("set a URL before turning forwarding on"));
        mvc.perform(admin(post("/api/inboxes"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A\",\"signatureScheme\":\"HMAC\",\"signatureSecret\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.signatureHeader").exists());
        mvc.perform(admin(post("/api/inboxes"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A\",\"signatureScheme\":\"GITHUB\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.signatureSecret").exists());
        mvc.perform(admin(post("/api/inboxes"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A\",\"forwardUrl\":\"file:///etc/passwd\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.forwardUrl").value("must be an http or https URL"));
        mvc.perform(admin(post("/api/inboxes"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"responseStatus\":99}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.name").exists())
                .andExpect(jsonPath("$.fields.responseStatus").exists());
    }

    @Test
    void secretIsNeverSentBackAndSurvivesUpdates() throws Exception {
        JsonNode inbox = createInbox(
                "{\"name\":\"GH\",\"signatureScheme\":\"GITHUB\",\"signatureSecret\":\"topsecret\"}");
        assertThat(inbox.has("signatureSecret")).isFalse();
        assertThat(inbox.get("signatureSecretSet").asBoolean()).isTrue();
        long id = inbox.get("id").asLong();

        mvc.perform(admin(put("/api/inboxes/" + id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"GH renamed\",\"responseStatus\":202}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("GH renamed"))
                .andExpect(jsonPath("$.responseStatus").value(202))
                .andExpect(jsonPath("$.signatureSecretSet").value(true));
        assertThat(inboxes.findById(id).orElseThrow().getSignatureSecret()).isEqualTo("topsecret");

        mvc.perform(admin(put("/api/inboxes/" + id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"GH\",\"signatureScheme\":\"NONE\",\"signatureSecret\":\"\"}"))
                .andExpect(jsonPath("$.signatureSecretSet").value(false));
    }

    @Test
    void slugCantChange() throws Exception {
        JsonNode inbox = createInbox("{\"name\":\"A\",\"slug\":\"fixed-slug\"}");
        mvc.perform(admin(put("/api/inboxes/" + inbox.get("id").asLong()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A\",\"slug\":\"other-slug\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.slug").exists());
    }

    @Test
    void listCountsRequestsAndDeleteRemovesEverything() throws Exception {
        JsonNode inbox = createInbox("{\"name\":\"A\",\"slug\":\"count-me\"}");
        mvc.perform(post("/h/count-me").content("one")).andExpect(status().isOk());
        mvc.perform(post("/h/count-me").content("two")).andExpect(status().isOk());

        createInbox("{\"name\":\"B\",\"slug\":\"empty-one\"}");
        mvc.perform(admin(get("/api/inboxes")))
                .andExpect(jsonPath("$[0].slug").value("empty-one"))
                .andExpect(jsonPath("$[0].requestCount").value(0))
                .andExpect(jsonPath("$[1].requestCount").value(2));

        mvc.perform(admin(delete("/api/inboxes/" + inbox.get("id").asLong()))).andExpect(status().isNoContent());
        assertThat(requests.count()).isZero();
        mvc.perform(admin(get("/api/inboxes/" + inbox.get("id").asLong()))).andExpect(status().isNotFound());
    }

    @Test
    void clearKeepsTheInbox() throws Exception {
        JsonNode inbox = createInbox("{\"name\":\"A\",\"slug\":\"clear-me\"}");
        mvc.perform(post("/h/clear-me").content("one"));
        long id = inbox.get("id").asLong();
        mvc.perform(admin(delete("/api/inboxes/" + id + "/requests"))).andExpect(jsonPath("$.deleted").value(1));
        assertThat(inboxes.existsById(id)).isTrue();
        assertThat(requests.count()).isZero();
    }

    @Test
    void aReplyContentTypeThatCantBeSentIsRefused() throws Exception {
        for (String type : new String[] {"nonsense", "", "text/"}) {
            mvc.perform(admin(post("/api/inboxes"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(java.util.Map.of("name", "A", "responseContentType", type))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fields.responseContentType").exists());
        }
        createInbox("{\"name\":\"A\",\"slug\":\"typed\",\"responseContentType\":\"text/plain; charset=utf-8\"}");
        mvc.perform(post("/h/typed").content("x"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Content-Type", "text/plain; charset=utf-8"));
    }

    @Test
    void signatureHeaderMustBeAHeaderName() throws Exception {
        mvc.perform(admin(post("/api/inboxes"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A\",\"signatureScheme\":\"HMAC\",\"signatureSecret\":\"k\","
                                + "\"signatureHeader\":\"X Sig: 1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.signatureHeader").value("not a valid header name"));
    }

    @Test
    void loweringTheLimitTrimsRightAway() throws Exception {
        JsonNode inbox = createInbox("{\"name\":\"A\",\"slug\":\"shrink-me\"}");
        for (int i = 0; i < 5; i++) mvc.perform(post("/h/shrink-me").content("n" + i));
        mvc.perform(admin(put("/api/inboxes/" + inbox.get("id").asLong()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A\",\"maxRequests\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestCount").value(2));
        assertThat(requests.findAll()).extracting(r -> new String(r.getBody())).containsExactlyInAnyOrder("n3", "n4");
    }
}
