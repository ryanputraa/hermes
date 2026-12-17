package io.github.ryanputraa.hermes.capture;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ryanputraa.hermes.signature.SignatureStatus;
import io.github.ryanputraa.hermes.support.Wait;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter.DataWithMediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class LiveFeedTest {

    /** Collects what would have gone down the wire. */
    static class RecordingEmitter extends SseEmitter {
        final List<String> events = new CopyOnWriteArrayList<>();
        volatile boolean broken;
        volatile boolean completed;
        volatile CountDownLatch gate;

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (gate != null) {
                try {
                    gate.await();
                } catch (InterruptedException e) {
                    throw new IOException(e);
                }
            }
            if (broken) throw new IOException("client went away");
            Set<DataWithMediaType> parts = builder.build();
            StringBuilder text = new StringBuilder();
            for (DataWithMediaType part : parts) {
                Object data = part.getData();
                text.append(data instanceof String s ? s : Jackson2ObjectMapperBuilder.json().build().valueToTree(data).toString());
            }
            events.add(text.toString());
        }

        @Override
        public void complete() {
            completed = true;
        }
    }

    private static RequestSummary summary(long id, long inbox) {
        return new RequestSummary(id, inbox, "POST", "/x", null, "application/json", 2, false, "127.0.0.1",
                Instant.EPOCH, SignatureStatus.UNCHECKED, null);
    }

    @Test
    void sendsOnlyToListenersOfThatInbox() {
        LiveFeed feed = new LiveFeed();
        RecordingEmitter a = new RecordingEmitter();
        RecordingEmitter b = new RecordingEmitter();
        feed.register(1, a);
        feed.register(2, b);

        feed.publish(summary(10, 1));
        feed.publishUpdate(summary(10, 1));

        Wait.until(() -> a.events.size() == 2);
        assertThat(a.events.get(0)).contains("event:request").contains("\"id\":10");
        assertThat(a.events.get(1)).contains("event:update");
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
        Wait.until(() -> feed.listenerCount(1) == 1);
        feed.heartbeat();

        Wait.until(() -> fine.events.size() == 2);
        assertThat(fine.events.get(1)).contains("ping");
    }

    @Test
    void aStalledBrowserDoesNotHoldUpThePublisherAndIsDroppedWhenItFallsBehind() {
        LiveFeed feed = new LiveFeed();
        RecordingEmitter stalled = new RecordingEmitter();
        stalled.gate = new CountDownLatch(1);
        RecordingEmitter fine = new RecordingEmitter();
        feed.register(1, stalled);
        feed.register(1, fine);

        // In batches, so the healthy listener keeps up while the stalled one falls a whole queue behind.
        long start = System.nanoTime();
        for (int batch = 0; batch < 6; batch++) {
            for (int i = 0; i < 50; i++) {
                feed.publish(summary(batch * 50 + i, 1));
            }
            int sent = (batch + 1) * 50;
            Wait.until(() -> fine.events.size() == sent);
        }
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));

        assertThat(feed.listenerCount(1)).isEqualTo(1);
        stalled.gate.countDown();
        Wait.until(() -> stalled.completed);
    }

    @Test
    void deletingTheInboxTellsItsListenersAndClosesThem() {
        LiveFeed feed = new LiveFeed();
        RecordingEmitter open = new RecordingEmitter();
        feed.register(3, open);
        feed.closeInbox(3);
        Wait.until(() -> open.completed);
        assertThat(open.events).singleElement().asString().contains("event:deleted");
        assertThat(feed.listenerCount(3)).isZero();
    }

    @Test
    void stoppingClosesEveryStream() {
        LiveFeed feed = new LiveFeed();
        feed.start();
        RecordingEmitter one = new RecordingEmitter();
        RecordingEmitter two = new RecordingEmitter();
        feed.register(1, one);
        feed.register(2, two);
        feed.stop();
        assertThat(feed.isRunning()).isFalse();
        Wait.until(() -> one.completed && two.completed);
        assertThat(feed.listenerCount(1) + feed.listenerCount(2)).isZero();
    }
}
