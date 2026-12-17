package io.github.ryanputraa.hermes.capture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.ryanputraa.hermes.signature.SignatureVerifier;
import io.github.ryanputraa.hermes.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

class CaptureIT extends IntegrationTest {

    @Autowired RetentionJob retention;

    private long latestId() {
        return requests.findAll().stream().mapToLong(CapturedRequest::getId).max().orElseThrow();
    }

    private JsonNode detail(long id) throws Exception {
        return json.readTree(mvc.perform(admin(get("/api/requests/" + id)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    }

    @Test
    void storesTheRequestAndAnswersWithTheInboxReply() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"hook-a\",\"responseStatus\":202,"
                + "\"responseContentType\":\"text/plain\",\"responseBody\":\"thanks\"}");

        mvc.perform(post("/h/hook-a/github/push?delivery=1&x=y")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-Multi", "one", "two")
                        .content("{\"ref\":\"main\"}"))
                .andExpect(status().isAccepted())
                .andExpect(content().string("thanks"))
                .andExpect(header().exists("X-Hermes-Request-Id"));

        JsonNode d = detail(latestId());
        assertThat(d.get("method").asText()).isEqualTo("POST");
        assertThat(d.get("path").asText()).isEqualTo("/github/push");
        assertThat(d.get("query").asText()).isEqualTo("delivery=1&x=y");
        assertThat(d.get("inboxSlug").asText()).isEqualTo("hook-a");
        assertThat(d.get("body").get("encoding").asText()).isEqualTo("utf8");
        assertThat(d.get("body").get("content").asText()).isEqualTo("{\"ref\":\"main\"}");
        assertThat(d.get("signatureStatus").asText()).isEqualTo("UNCHECKED");
        assertThat(d.get("headers").toString())
                .contains("{\"name\":\"X-GitHub-Event\",\"value\":\"push\"}")
                .contains("{\"name\":\"X-Multi\",\"value\":\"one\"}")
                .contains("{\"name\":\"X-Multi\",\"value\":\"two\"}");
    }

    @Test
    void anyMethodAndTheBarePathWork() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"any-method\"}");
        HttpMethod[] methods = {HttpMethod.GET, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.OPTIONS,
                HttpMethod.HEAD, HttpMethod.valueOf("PURGE")};
        for (HttpMethod m : methods) {
            mvc.perform(request(m, "/h/any-method")).andExpect(status().isOk());
        }
        assertThat(requests.findAll()).extracting(CapturedRequest::getMethod)
                .containsExactlyInAnyOrder("GET", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD", "PURGE");
        assertThat(requests.findAll()).extracting(CapturedRequest::getPath).containsOnly("");
    }

    @Test
    void unknownInboxIs404() throws Exception {
        mvc.perform(post("/h/nope-nope").content("x"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("no inbox called nope-nope"));
    }

    @Test
    void formBodiesAreKeptRaw() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"form-in\"}");
        mvc.perform(put("/h/form-in").contentType(MediaType.APPLICATION_FORM_URLENCODED).content("a=1&b=two"))
                .andExpect(status().isOk());
        assertThat(new String(requests.findAll().getFirst().getBody(), StandardCharsets.UTF_8)).isEqualTo("a=1&b=two");
    }

    @Test
    void bigBodiesAreCutAtTheLimit() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"big-body\"}");
        mvc.perform(post("/h/big-body").content("x".repeat(100))).andExpect(status().isOk());
        JsonNode d = detail(latestId());
        assertThat(d.get("truncated").asBoolean()).isTrue();
        assertThat(d.get("bodySize").asLong()).isEqualTo(100);
        assertThat(d.get("body").get("content").asText()).hasSize(64);
    }

    @Test
    void binaryBodiesComeBackAsBase64AndRaw() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"binary-in\"}");
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0, (byte) 0xff};
        mvc.perform(post("/h/binary-in").contentType(MediaType.IMAGE_PNG).content(png)).andExpect(status().isOk());
        long id = latestId();
        assertThat(detail(id).get("body").get("encoding").asText()).isEqualTo("base64");
        mvc.perform(admin(get("/api/requests/" + id + "/raw")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(content().bytes(png));
    }

    @Test
    void githubSignatureIsCheckedOnArrival() throws Exception {
        createInbox("{\"name\":\"GH\",\"slug\":\"gh-signed\",\"signatureScheme\":\"GITHUB\",\"signatureSecret\":\"k\"}");
        byte[] body = "{\"zen\":\"Keep it simple.\"}".getBytes(StandardCharsets.UTF_8);
        String sig = "sha256=" + HexFormat.of().formatHex(SignatureVerifier.hmacSha256("k".getBytes(), body));

        mvc.perform(post("/h/gh-signed").header("X-Hub-Signature-256", sig).content(body));
        assertThat(detail(latestId()).get("signatureStatus").asText()).isEqualTo("VALID");

        mvc.perform(post("/h/gh-signed").header("X-Hub-Signature-256", sig).content("tampered"));
        assertThat(detail(latestId()).get("signatureStatus").asText()).isEqualTo("INVALID");

        mvc.perform(post("/h/gh-signed").content(body));
        JsonNode missing = detail(latestId());
        assertThat(missing.get("signatureStatus").asText()).isEqualTo("MISSING");
        assertThat(missing.get("signatureDetail").asText()).isEqualTo("no X-Hub-Signature-256 header");
    }

    @Test
    void aCutBodyIsReportedAsCutNotForged() throws Exception {
        createInbox("{\"name\":\"GH\",\"slug\":\"gh-big\",\"signatureScheme\":\"GITHUB\",\"signatureSecret\":\"k\"}");
        mvc.perform(post("/h/gh-big").header("X-Hub-Signature-256", "sha256=00").content("y".repeat(100)));
        assertThat(detail(latestId()).get("signatureDetail").asText()).contains("cut");

        mvc.perform(post("/h/gh-big").content("y".repeat(100)));
        assertThat(detail(latestId()).get("signatureStatus").asText()).isEqualTo("MISSING");
    }

    @Test
    void aCutBodyIsUncheckedWhenTheInboxDoesntCheckSignatures() throws Exception {
        JsonNode inbox = createInbox(
                "{\"name\":\"GH\",\"slug\":\"was-signed\",\"signatureScheme\":\"GITHUB\",\"signatureSecret\":\"k\"}");
        // Switch checking off but leave the secret stored.
        mvc.perform(admin(put("/api/inboxes/" + inbox.get("id").asLong()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"GH\",\"signatureScheme\":\"NONE\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/h/was-signed").content("z".repeat(100)));
        JsonNode d = detail(latestId());
        assertThat(d.get("truncated").asBoolean()).isTrue();
        assertThat(d.get("signatureStatus").asText()).isEqualTo("UNCHECKED");
    }

    @Test
    void inboxKeepsOnlyItsNewestRequests() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"small-box\",\"maxRequests\":3}");
        createInbox("{\"name\":\"B\",\"slug\":\"other-box\"}");
        mvc.perform(post("/h/other-box").content("keep"));
        for (int i = 1; i <= 5; i++) {
            mvc.perform(post("/h/small-box").content("n" + i));
        }
        long inbox = inboxes.findBySlug("small-box").orElseThrow().getId();
        String bodies = json.readTree(mvc.perform(admin(get("/api/inboxes/" + inbox + "/requests")))
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .findValues("id")
                .stream()
                .map(id -> new String(requests.findById(id.asLong()).orElseThrow().getBody()))
                .toList()
                .toString();
        assertThat(bodies).isEqualTo("[n5, n4, n3]");
        assertThat(requests.count()).isEqualTo(4);
    }

    @Test
    void listPagesNewestFirst() throws Exception {
        JsonNode inbox = createInbox("{\"name\":\"A\",\"slug\":\"paged-box\"}");
        for (int i = 0; i < 5; i++) mvc.perform(post("/h/paged-box").content("x"));
        long id = inbox.get("id").asLong();
        JsonNode first = json.readTree(mvc.perform(admin(get("/api/inboxes/" + id + "/requests?limit=2")))
                .andReturn().getResponse().getContentAsString());
        assertThat(first).hasSize(2);
        long last = first.get(1).get("id").asLong();
        JsonNode second = json.readTree(mvc.perform(admin(get("/api/inboxes/" + id + "/requests?limit=2&before=" + last)))
                .andReturn().getResponse().getContentAsString());
        assertThat(second.get(0).get("id").asLong()).isLessThan(last);
        mvc.perform(admin(get("/api/inboxes/999999/requests"))).andExpect(status().isNotFound());
    }

    @Test
    void retentionDeletesOldRequests() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"old-stuff\"}");
        mvc.perform(post("/h/old-stuff").content("old"));
        clock.advance(Duration.ofHours(23));
        mvc.perform(post("/h/old-stuff").content("new"));
        clock.advance(Duration.ofHours(2));

        long oldId = requests.findAll().stream().mapToLong(CapturedRequest::getId).min().orElseThrow();
        deliveries.save(new io.github.ryanputraa.hermes.forward.Delivery(oldId,
                io.github.ryanputraa.hermes.forward.Delivery.Kind.REPLAY, "http://x/", 1,
                new io.github.ryanputraa.hermes.forward.Forwarder.Attempt(200, null, 1, null), clock.instant()));

        assertThat(retention.purge()).isEqualTo(1);
        assertThat(requests.findAll()).extracting(r -> new String(r.getBody())).containsExactly("new");
        // The database cascades the delete to the delivery log.
        assertThat(deliveries.count()).isZero();
    }

    @Test
    void deleteOneRequest() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"del-one\"}");
        mvc.perform(post("/h/del-one").content("x"));
        long id = latestId();
        mvc.perform(admin(delete("/api/requests/" + id))).andExpect(status().isNoContent());
        mvc.perform(admin(get("/api/requests/" + id))).andExpect(status().isNotFound());
    }

    @Test
    void oversizedPartsAreRefusedWithAClearStatusInsteadOfAServerError() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"limits\"}");
        mvc.perform(post("/h/limits/" + "a".repeat(2100)).content("x"))
                .andExpect(status().isUriTooLong())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("path")));
        mvc.perform(post("/h/limits?q=" + "b".repeat(8200)).content("x")).andExpect(status().isUriTooLong());
        mvc.perform(request(HttpMethod.valueOf("VERYLONGMETHODNAMEXX"), "/h/limits")).andExpect(status().isNotImplemented());
        var many = post("/h/limits").content("x");
        for (int i = 0; i < 70; i++) many.header("X-Filler-" + i, "v".repeat(1000));
        mvc.perform(many).andExpect(status().isRequestHeaderFieldsTooLarge());
        assertThat(requests.count()).isZero();
    }

    @Test
    void aLongContentTypeIsStoredCutButKeptWholeInTheHeaders() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"long-type\"}");
        String type = "text/plain; x=" + "a".repeat(400);
        mvc.perform(post("/h/long-type").header("Content-Type", type).content("x")).andExpect(status().isOk());
        JsonNode d = detail(latestId());
        assertThat(d.get("contentType").asText()).hasSize(300);
        assertThat(d.get("headers").toString()).contains(type);
    }

    @Test
    void subPathIsCutAfterTheSlugEvenWhenTheSlugIsSpelledOddly() throws Exception {
        createInbox("{\"name\":\"A\",\"slug\":\"odd-slug\"}");
        mvc.perform(post(java.net.URI.create("/h/odd-slug;v=1/a%20b/c")).content("x")).andExpect(status().isOk());
        assertThat(detail(latestId()).get("path").asText()).isEqualTo("/a%20b/c");
        mvc.perform(post("/h/odd-slug;v=1").content("x")).andExpect(status().isOk());
        assertThat(detail(latestId()).get("path").asText()).isEmpty();
    }
}
