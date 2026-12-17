package io.github.ryanputraa.hermes.capture;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Pushes new requests to every browser that has the inbox open, over server-sent events.
 *
 * <p>Each listener gets a small queue and a virtual thread that writes it out, so whoever publishes (usually the
 * thread answering a webhook sender) never waits on a slow or stalled browser. A listener that falls a whole queue
 * behind is closed; the browser reconnects and reloads the list.
 */
@Component
public class LiveFeed implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(LiveFeed.class);

    static final Duration TIMEOUT = Duration.ofMinutes(30);
    static final int QUEUE = 256;

    private final Map<Long, List<Listener>> listeners = new ConcurrentHashMap<>();
    private volatile boolean running;

    public SseEmitter subscribe(long inboxId) {
        SseEmitter emitter = new SseEmitter(TIMEOUT.toMillis());
        Listener listener = register(inboxId, emitter);
        listener.offer(SseEmitter.event().name("ready").data("{}", MediaType.APPLICATION_JSON));
        return emitter;
    }

    Listener register(long inboxId, SseEmitter emitter) {
        Listener listener = new Listener(inboxId, emitter);
        listeners.computeIfAbsent(inboxId, k -> new CopyOnWriteArrayList<>()).add(listener);
        emitter.onCompletion(listener::close);
        emitter.onTimeout(listener::close);
        emitter.onError(e -> listener.close());
        Thread.ofVirtual().name("live-feed-" + inboxId).start(listener::run);
        return listener;
    }

    /** A new request arrived. */
    public void publish(RequestSummary summary) {
        send(summary.inboxId(), SseEmitter.event().id(String.valueOf(summary.id())).name("request").data(summary, MediaType.APPLICATION_JSON));
    }

    /** A request already shown changed, such as its forwarding state. */
    public void publishUpdate(RequestSummary summary) {
        send(summary.inboxId(), SseEmitter.event().name("update").data(summary, MediaType.APPLICATION_JSON));
    }

    /** The inbox is gone: say so and end its streams, so pages showing it don't wait for requests that won't come. */
    public void closeInbox(long inboxId) {
        for (Listener l : listeners.getOrDefault(inboxId, List.of())) {
            l.offer(SseEmitter.event().name("deleted").data("{}", MediaType.APPLICATION_JSON));
            l.close();
        }
    }

    public int listenerCount(long inboxId) {
        return listeners.getOrDefault(inboxId, List.of()).size();
    }

    /** A comment every so often keeps proxies from closing idle streams and finds dead ones. */
    @Scheduled(fixedDelay = 25_000)
    void heartbeat() {
        listeners.keySet().forEach(id -> send(id, SseEmitter.event().comment("ping")));
    }

    private void send(long inboxId, SseEmitter.SseEventBuilder event) {
        for (Listener l : listeners.getOrDefault(inboxId, List.of())) {
            l.offer(event);
        }
    }

    private void remove(Listener listener) {
        listeners.computeIfPresent(listener.inboxId, (k, list) -> {
            list.remove(listener);
            return list.isEmpty() ? null : list;
        });
    }

    @Override
    public void start() {
        running = true;
    }

    /**
     * Ends every stream before the web server's graceful shutdown starts waiting for open requests; otherwise each
     * open inbox page would hold shutdown up for the whole grace period.
     */
    @Override
    public void stop() {
        running = false;
        listeners.values().forEach(list -> list.forEach(Listener::close));
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** One open stream and the thread that writes to it. */
    final class Listener {

        private static final Object CLOSE = new Object();

        final long inboxId;
        final SseEmitter emitter;
        private final BlockingQueue<Object> queue = new ArrayBlockingQueue<>(QUEUE + 1);
        private volatile boolean closed;

        Listener(long inboxId, SseEmitter emitter) {
            this.inboxId = inboxId;
            this.emitter = emitter;
        }

        void offer(SseEmitter.SseEventBuilder event) {
            if (closed) return;
            // One slot stays free for CLOSE, so a full queue can always be shut.
            if (queue.size() >= QUEUE || !queue.offer(event)) {
                log.debug("Live feed listener for inbox {} fell behind; closing it", inboxId);
                close();
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            remove(this);
            if (!queue.offer(CLOSE)) {
                // Full after a race between publishers; what's queued doesn't matter any more.
                queue.clear();
                queue.offer(CLOSE);
            }
        }

        void run() {
            try {
                while (true) {
                    Object next = queue.take();
                    if (next == CLOSE) {
                        emitter.complete();
                        return;
                    }
                    emitter.send((SseEmitter.SseEventBuilder) next);
                }
            } catch (IOException | IllegalStateException e) {
                // The browser went away, or the emitter was already finished.
                close();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                close();
            }
        }
    }
}
