package io.github.ryanputraa.kurir.capture;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Pushes new requests to every browser that has the inbox open, over server-sent events. */
@Component
public class LiveFeed {

    static final Duration TIMEOUT = Duration.ofMinutes(30);

    private final Map<Long, List<SseEmitter>> listeners = new ConcurrentHashMap<>();

    public SseEmitter subscribe(long inboxId) {
        SseEmitter emitter = new SseEmitter(TIMEOUT.toMillis());
        register(inboxId, emitter);
        try {
            emitter.send(SseEmitter.event().name("ready").data("{}", MediaType.APPLICATION_JSON));
        } catch (IOException e) {
            remove(inboxId, emitter);
        }
        return emitter;
    }

    void register(long inboxId, SseEmitter emitter) {
        listeners.computeIfAbsent(inboxId, k -> new CopyOnWriteArrayList<>()).add(emitter);
        emitter.onCompletion(() -> remove(inboxId, emitter));
        emitter.onTimeout(() -> remove(inboxId, emitter));
        emitter.onError(e -> remove(inboxId, emitter));
    }

    public void publish(RequestSummary summary) {
        send(summary.inboxId(), SseEmitter.event().id(String.valueOf(summary.id())).name("request").data(summary, MediaType.APPLICATION_JSON));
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
        for (SseEmitter emitter : listeners.getOrDefault(inboxId, List.of())) {
            try {
                emitter.send(event);
            } catch (IOException | IllegalStateException e) {
                remove(inboxId, emitter);
            }
        }
    }

    private void remove(long inboxId, SseEmitter emitter) {
        listeners.computeIfPresent(inboxId, (k, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }
}
