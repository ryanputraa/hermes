package io.github.ryanputraa.hermes.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryanputraa.hermes.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

class WebAppIT extends IntegrationTest {

    @Test
    void theAppsOwnRoutesLoadIndexHtml() throws Exception {
        for (String path : new String[] {"/new", "/i/3", "/i/3/settings", "/i/3/42"}) {
            mvc.perform(get(path)).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
        }
    }

    @Test
    void otherPathsAreNotTheApp() throws Exception {
        for (String path : new String[] {"/i/abc", "/i/3/settings/x", "/nothing-here"}) {
            MvcResult result = mvc.perform(get(path)).andReturn();
            assertThat(result.getResponse().getForwardedUrl()).as(path).isNull();
        }
    }

    @Test
    void hashedAssetsAreCachedForGoodAndTheRestIsRevalidated() throws Exception {
        mvc.perform(get("/assets/probe-3f9a1c.js"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"));
        mvc.perform(get("/probe.txt"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache"));
    }

    @Test
    void theAppAndApiGetBrowserHardening() throws Exception {
        for (var request : new org.springframework.test.web.servlet.RequestBuilder[] {
                get("/probe.txt"), admin(get("/api/inboxes")), get("/api/inboxes")}) {
            MvcResult result = mvc.perform(request).andReturn();
            var response = result.getResponse();
            assertThat(response.getHeader("Content-Security-Policy")).contains("default-src 'self'", "frame-ancestors 'none'");
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getHeader("X-Frame-Options")).isEqualTo("DENY");
            assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        }
    }

    @Test
    void inboxUrlsAnswerSendersUntouched() throws Exception {
        createInbox("{\"name\":\"plain\",\"slug\":\"plain-one\",\"responseContentType\":\"text/html\",\"responseBody\":\"<p>hi</p>\"}");
        mvc.perform(post("/h/plain-one").content("x"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Content-Security-Policy"))
                .andExpect(header().doesNotExist("X-Frame-Options"));
    }
}
