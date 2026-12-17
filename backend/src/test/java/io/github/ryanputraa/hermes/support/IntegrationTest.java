package io.github.ryanputraa.hermes.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ryanputraa.hermes.capture.CapturedRequestRepository;
import io.github.ryanputraa.hermes.forward.DeliveryRepository;
import io.github.ryanputraa.hermes.inbox.InboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestBeans.class)
public abstract class IntegrationTest {

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected InboxRepository inboxes;
    @Autowired protected CapturedRequestRepository requests;
    @Autowired protected DeliveryRepository deliveries;
    @Autowired protected MutableClock clock;

    @BeforeEach
    void resetState() {
        deliveries.deleteAll();
        requests.deleteAll();
        inboxes.deleteAll();
        clock.set(TestBeans.START);
    }

    protected static MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder builder) {
        return builder.header("Authorization", "Bearer test-token");
    }

    /** Creates an inbox through the API and returns the response as JSON. */
    protected JsonNode createInbox(String body) throws Exception {
        String response = mvc.perform(admin(post("/api/inboxes"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return json.readTree(response);
    }
}
