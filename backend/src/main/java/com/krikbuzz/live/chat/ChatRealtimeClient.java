package com.krikbuzz.live.chat;

import tools.jackson.databind.ObjectMapper;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Chat-specific bounded writer; it never shares or changes the ball event cursor. */
public final class ChatRealtimeClient {
    private static final int OUTBOUND_CAPACITY = 64;
    private static final int LIVE_DURING_REPLAY_CAPACITY = 128;
    private static final int MAX_EVENT_BYTES = 8192;
    private static final CloseStatus SLOW_CLIENT = new CloseStatus(1013, "Catch up from REST history and reconnect");
    private final String matchId;
    private final WebSocketSession session;
    private final ObjectMapper mapper;
    private final Executor sender;
    private final Runnable onClose;
    private final ArrayBlockingQueue<String> outbound = new ArrayBlockingQueue<>(OUTBOUND_CAPACITY);
    private final TreeMap<Long, ChatMessageDto> liveDuringReplay = new TreeMap<>();
    private final AtomicBoolean draining = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private long lastQueuedSeq;
    private boolean replaying = true;

    public ChatRealtimeClient(String matchId, WebSocketSession session, ObjectMapper mapper, Executor sender, Runnable onClose) {
        this.matchId = matchId; this.session = new ConcurrentWebSocketSessionDecorator(session, 3000, 64 * 1024);
        this.mapper = mapper; this.sender = sender; this.onClose = onClose;
    }

    public synchronized void beginReplay(long cursor, long boundary) {
        lastQueuedSeq = cursor;
        liveDuringReplay.headMap(boundary, true).clear();
    }

    public synchronized boolean offerReplay(ChatMessageDto message) {
        if (closed.get() || !matchId.equals(message.matchId())) return false;
        return queueInOrder(message);
    }

    public synchronized void offerLive(ChatMessageDto message) {
        if (closed.get() || !matchId.equals(message.matchId()) || message.chatSeq() <= lastQueuedSeq) return;
        if (replaying) {
            liveDuringReplay.putIfAbsent(message.chatSeq(), message);
            if (liveDuringReplay.size() > LIVE_DURING_REPLAY_CAPACITY) close(SLOW_CLIENT);
        } else queueInOrder(message);
    }

    public synchronized boolean finishReplay(long boundary) {
        if (closed.get()) return false;
        if (lastQueuedSeq != boundary) { close(SLOW_CLIENT); return false; }
        for (Map.Entry<Long, ChatMessageDto> entry : liveDuringReplay.tailMap(boundary, false).entrySet()) {
            if (!queueInOrder(entry.getValue())) return false;
        }
        liveDuringReplay.clear();
        replaying = false;
        return true;
    }

    private boolean queueInOrder(ChatMessageDto message) {
        if (message.chatSeq() <= lastQueuedSeq) return true;
        if (message.chatSeq() != lastQueuedSeq + 1) { close(SLOW_CLIENT); return false; }
        try {
            String json = mapper.writeValueAsString(message);
            if (json.getBytes(StandardCharsets.UTF_8).length > MAX_EVENT_BYTES) { close(new CloseStatus(1009, "Chat event exceeds message limit")); return false; }
            if (!outbound.offer(json)) { close(SLOW_CLIENT); return false; }
            lastQueuedSeq = message.chatSeq();
            scheduleDrain();
            return true;
        } catch (Exception failure) {
            close(new CloseStatus(1011, "Unable to encode chat event"));
            return false;
        }
    }

    private void scheduleDrain() {
        if (closed.get() || !draining.compareAndSet(false, true)) return;
        try { sender.execute(this::drain); }
        catch (RejectedExecutionException rejected) { draining.set(false); close(SLOW_CLIENT); }
    }

    private void drain() {
        try {
            String next;
            while (!closed.get() && (next = outbound.poll()) != null) session.sendMessage(new TextMessage(next));
        } catch (Exception failure) { close(new CloseStatus(1011, "Chat socket send failed; reconnect and fetch REST history")); }
        finally { draining.set(false); if (!closed.get() && !outbound.isEmpty()) scheduleDrain(); }
    }

    public void close(CloseStatus status) {
        if (!closed.compareAndSet(false, true)) return;
        outbound.clear();
        synchronized (this) { liveDuringReplay.clear(); }
        onClose.run();
        try { if (session.isOpen()) session.close(status); } catch (Exception ignored) { }
    }

    public boolean isClosed() { return closed.get(); }
}
