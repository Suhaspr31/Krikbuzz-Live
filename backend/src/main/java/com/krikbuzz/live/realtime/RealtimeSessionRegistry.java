package com.krikbuzz.live.realtime;

import org.springframework.stereotype.Component;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** In-process fan-out for one application instance. PostgreSQL remains the replay source. */
@Component
public class RealtimeSessionRegistry {
    private static final int MAX_SESSIONS=100;
    private final ConcurrentHashMap<String, Set<RealtimeClient>> sessions = new ConcurrentHashMap<>();
    private final AtomicInteger active = new AtomicInteger();
    public boolean register(String matchId, RealtimeClient client) {
        if(active.incrementAndGet()>MAX_SESSIONS){active.decrementAndGet();return false;}
        if(!sessions.computeIfAbsent(matchId, ignored -> ConcurrentHashMap.newKeySet()).add(client)){active.decrementAndGet();return false;}
        return true;
    }
    public void unregister(String matchId, RealtimeClient client) {
        Set<RealtimeClient> clients = sessions.get(matchId);
        if (clients != null) {
            boolean removed=clients.remove(client);
            if(removed)active.decrementAndGet();
            if (clients.isEmpty()) sessions.remove(matchId, clients);
        }
    }
    public void publish(BallEvent event) {
        Set<RealtimeClient> clients = sessions.get(event.matchId());
        if (clients != null) clients.forEach(client -> client.offerLive(event));
    }
    public int activeSessions() { return active.get(); }
}
