package nyu.cs6103.courtwatch.sse;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import jakarta.annotation.PreDestroy;

/**
 * Thread-safe registry of open schedule pages. Broadcasts run on a dedicated thread so a slow
 * browser never blocks a request thread or a background worker.
 */
@Component
public class SseRegistry {

    private static final Logger log = LoggerFactory.getLogger(SseRegistry.class);
    private static final long EMITTER_TIMEOUT_MILLIS = 30 * 60 * 1000L;

    private final Map<LocalDate, Set<SseEmitter>> subscribers = new ConcurrentHashMap<>();
    private final ExecutorService broadcaster = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "sse-broadcaster");
        thread.setDaemon(true);
        return thread;
    });

    public SseEmitter subscribe(LocalDate date) {
        SseEmitter emitter = register(date, new SseEmitter(EMITTER_TIMEOUT_MILLIS));
        try {
            // Without a first frame the response headers are not flushed and the browser never sees "open".
            emitter.send(SseEmitter.event().name("ready").data(Map.of("date", date.toString())));
        } catch (IOException exception) {
            emitter.completeWithError(exception);
        }
        return emitter;
    }

    public SseEmitter register(LocalDate date, SseEmitter emitter) {
        Set<SseEmitter> forDate = subscribers.computeIfAbsent(date, key -> new CopyOnWriteArraySet<>());
        forDate.add(emitter);
        emitter.onCompletion(() -> forDate.remove(emitter));
        emitter.onTimeout(() -> forDate.remove(emitter));
        emitter.onError(error -> forDate.remove(emitter));
        return emitter;
    }

    public int subscriberCount(LocalDate date) {
        Set<SseEmitter> forDate = subscribers.get(date);
        return forDate == null ? 0 : forDate.size();
    }

    public void broadcast(LocalDate date, String reason) {
        broadcaster.execute(() -> sendToAll(date, SseEmitter.event()
                .name("schedule")
                .data(Map.of("date", date.toString(), "reason", reason))));
    }

    /** Comment frames keep proxies from closing idle streams and reveal dead connections. */
    @Scheduled(fixedDelay = 25_000)
    public void heartbeat() {
        for (LocalDate date : subscribers.keySet()) {
            broadcaster.execute(() -> sendToAll(date, SseEmitter.event().comment("keep-alive")));
        }
    }

    private void sendToAll(LocalDate date, SseEmitter.SseEventBuilder event) {
        Set<SseEmitter> forDate = subscribers.get(date);
        if (forDate == null) {
            return;
        }
        for (SseEmitter emitter : forDate) {
            try {
                emitter.send(event);
            } catch (IOException | IllegalStateException exception) {
                forDate.remove(emitter);
                log.debug("Removed disconnected SSE client for {}", date);
            }
        }
    }

    /** Closes open streams first, so graceful shutdown does not wait for browsers that never disconnect. */
    @EventListener(ContextClosedEvent.class)
    void completeAllOnShutdown() {
        subscribers.values().forEach(forDate -> forDate.forEach(SseEmitter::complete));
        subscribers.clear();
    }

    @PreDestroy
    void shutdown() {
        broadcaster.shutdownNow();
    }
}
