package com.krikbuzz.live.chat;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Process-local chat fan-out. REST history remains the reconnect source of truth. */
@Component
public class ChatSessionRegistry {
    private final int maxSessions;
    private final ConcurrentHashMap<String, Set<ChatRealtimeClient>> sessions = new ConcurrentHashMap<>();
    private final AtomicInteger active = new AtomicInteger();

    public ChatSessionRegistry(@Value("${app.chat.max-sessions:100}") int maxSessions) {
        if (maxSessions < 1 || maxSessions > 500) throw new IllegalArgumentException("Chat session limit must be between 1 and 500");
        this.maxSessions = maxSessions;
    }

    public boolean register(String matchId, ChatRealtimeClient client) {
        if (active.incrementAndGet() > maxSessions) { active.decrementAndGet(); return false; }
        if (!sessions.computeIfAbsent(matchId, ignored -> ConcurrentHashMap.newKeySet()).add(client)) {
            active.decrementAndGet(); return false;
        }
        return true;
    }

    public void unregister(String matchId, ChatRealtimeClient client) {
        Set<ChatRealtimeClient> matchSessions = sessions.get(matchId);
        if (matchSessions != null) {
            if (matchSessions.remove(client)) active.decrementAndGet();
            if (matchSessions.isEmpty()) sessions.remove(matchId, matchSessions);
        }
    }

    public void publish(ChatMessageDto message) {
        Set<ChatRealtimeClient> matchSessions = sessions.get(message.matchId());
        if (matchSessions != null) matchSessions.forEach(client -> client.offerLive(message));
    }

    public int activeSessions() { return active.get(); }
}
