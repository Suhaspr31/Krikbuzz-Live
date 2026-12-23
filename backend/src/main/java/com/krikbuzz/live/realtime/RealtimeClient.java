package com.krikbuzz.live.realtime;

import tools.jackson.databind.ObjectMapper;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/** One bounded event queue per socket; a shared bounded executor performs network writes. */
public final class RealtimeClient {
    private static final Logger log=LoggerFactory.getLogger(RealtimeClient.class);
    private static final int OUTBOUND_CAPACITY = 128;
    private static final int REPLAY_BUFFER_CAPACITY = 128;
    private static final int MAX_EVENT_BYTES = 4096;
    private static final CloseStatus SLOW_CLIENT = new CloseStatus(1013, "Reconnect from the last processed sequence");
    private final String matchId;
    private final WebSocketSession session;
    private final ObjectMapper mapper;
    private final Executor sender;
    private final Runnable onClose;
    private final ArrayBlockingQueue<String> outbound = new ArrayBlockingQueue<>(OUTBOUND_CAPACITY);
    private final TreeMap<Long, BallEvent> liveDuringReplay = new TreeMap<>();
    private final AtomicBoolean draining = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private long lastQueuedSeq;
    private boolean replaying = true;

    public RealtimeClient(String matchId, long since, WebSocketSession session, ObjectMapper mapper, Executor sender, Runnable onClose) {
        this.matchId = matchId;
        this.lastQueuedSeq = since;
        this.session = new ConcurrentWebSocketSessionDecorator(session, 3000, 64 * 1024);
        this.mapper = mapper;
        this.sender = sender;
        this.onClose = onClose;
    }

    public synchronized boolean offerReplay(BallEvent event) {
        if (closed.get()) return false;
        if (!matchId.equals(event.matchId())) return true;
        return queueInOrder(event);
    }

    public synchronized void offerLive(BallEvent event) {
        if (closed.get() || !matchId.equals(event.matchId()) || event.seq() <= lastQueuedSeq) return;
        if (replaying) {
            liveDuringReplay.putIfAbsent(event.seq(), event);
            if (liveDuringReplay.size() > REPLAY_BUFFER_CAPACITY) close(SLOW_CLIENT);
        } else queueInOrder(event);
    }

    public synchronized void finishReplay(long boundary) {
        if (closed.get()) return;
        if (lastQueuedSeq < boundary) { close(SLOW_CLIENT); return; }
        for (Map.Entry<Long, BallEvent> entry : liveDuringReplay.entrySet()) {
            if (entry.getKey() > boundary && !queueInOrder(entry.getValue())) return;
        }
        liveDuringReplay.clear();
        replaying = false;
    }

    private boolean queueInOrder(BallEvent event) {
        if (event.seq() <= lastQueuedSeq) return true;
        if (event.seq() != lastQueuedSeq + 1) { close(SLOW_CLIENT); return false; }
        final String json;
        try { json = mapper.writeValueAsString(event); }
        catch (Exception failure) { close(new CloseStatus(1011, "Unable to encode ball event")); return false; }
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_EVENT_BYTES) { close(new CloseStatus(1009, "Ball event exceeds message limit")); return false; }
        if (!outbound.offer(json)) { close(SLOW_CLIENT); return false; }
        lastQueuedSeq = event.seq();
        scheduleDrain();
        return true;
    }

    private void scheduleDrain() {
        if (closed.get() || !draining.compareAndSet(false, true)) return;
        try { sender.execute(this::drain); }
        catch (RejectedExecutionException rejected) {
            draining.set(false);
            close(SLOW_CLIENT);
        }
    }

    private void drain() {
        try {
            String message;
            while (!closed.get() && (message = outbound.poll()) != null) session.sendMessage(new TextMessage(message));
        } catch (Exception failure) {
            log.warn("WebSocket send failed for match {} session {}",matchId,session.getId(),failure);
            close(new CloseStatus(1011, "Socket send failed; reconnect and replay"));
        } finally {
            draining.set(false);
            if (!closed.get() && !outbound.isEmpty()) scheduleDrain();
        }
    }

    public void close(CloseStatus status) {
        if (!closed.compareAndSet(false, true)) return;
        outbound.clear();
        synchronized (this) { liveDuringReplay.clear(); }
        onClose.run();
        try { if (session.isOpen()) session.close(status); } catch (Exception failure) { log.debug("Socket close failed for session {}",session.getId(),failure); }
    }
    public boolean isClosed() { return closed.get(); }
}
