package io.github.ryanputraa.kurir.capture;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ryanputraa.kurir.signature.SignatureStatus;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter.DataWithMediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class LiveFeedTest {

    /** Collects what would have gone down the wire. */
    static class RecordingEmitter extends SseEmitter {
        final List<String> events = new ArrayList<>();
        boolean broken;

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (broken) throw new IOException("client went away");
            Set<DataWithMediaType> parts = builder.build();
            StringBuilder text = new StringBuilder();
            for (DataWithMediaType part : parts) {
                Object data = part.getData();
                text.append(data instanceof String s ? s : Jackson2ObjectMapperBuilder.json().build().valueToTree(data).toString());
            }
            events.add(text.toString());
        }
    }

    private static RequestSummary summary(long id, long inbox) {
        return new RequestSummary(id, inbox, "POST", "/x", null, "application/json", 2, false, "127.0.0.1",
                Instant.EPOCH, SignatureStatus.UNCHECKED);
    }

    @Test
    void sendsOnlyToListenersOfThatInbox() {
        LiveFeed feed = new LiveFeed();
        RecordingEmitter a = new RecordingEmitter();
        RecordingEmitter b = new RecordingEmitter();
        feed.register(1, a);
        feed.register(2, b);

        feed.publish(summary(10, 1));

        assertThat(a.events).singleElement().asString().contains("event:request").contains("\"id\":10");
        assertThat(b.events).isEmpty();
    }

    @Test
    void dropsListenersThatFail() {
        LiveFeed feed = new LiveFeed();
        RecordingEmitter gone = new RecordingEmitter();
        gone.broken = true;
        RecordingEmitter fine = new RecordingEmitter();
        feed.register(1, gone);
        feed.register(1, fine);

        feed.publish(summary(1, 1));
        feed.heartbeat();

        assertThat(feed.listenerCount(1)).isEqualTo(1);
        assertThat(fine.events).hasSize(2);
        assertThat(fine.events.get(1)).contains("ping");
    }
}
