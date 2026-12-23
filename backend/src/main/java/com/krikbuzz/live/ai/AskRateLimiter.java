package com.krikbuzz.live.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

@Component
public class AskRateLimiter {
    private static final int MAX_USERS = 10_000;
    private final int limit;
    private final Clock clock;
    private final Map<UUID, ArrayDeque<Instant>> calls = new HashMap<>();
    @Autowired
    public AskRateLimiter(@Value("${app.ai.ask-rate-per-minute:10}") int limit) { this(limit, Clock.systemUTC()); }
    AskRateLimiter(int limit, Clock clock) {
        if (limit < 1 || limit > 60) throw new IllegalArgumentException("Ask rate must be between 1 and 60 per minute");
        this.limit = limit; this.clock = clock;
    }
    public synchronized long acquire(UUID userId) {
        Instant now = clock.instant();
        ArrayDeque<Instant> userCalls = calls.get(userId);
        if (userCalls == null) {
            prune(now);
            if (calls.size() >= MAX_USERS) return 60;
            userCalls = new ArrayDeque<>(); calls.put(userId, userCalls);
        }
        while (!userCalls.isEmpty() && !userCalls.peekFirst().plusSeconds(60).isAfter(now)) userCalls.removeFirst();
        if (userCalls.size() >= limit) return Math.max(1, (Duration.between(now, userCalls.peekFirst().plusSeconds(60)).toMillis() + 999) / 1000);
        userCalls.addLast(now);
        return 0;
    }
    private void prune(Instant now) {
        Iterator<Map.Entry<UUID, ArrayDeque<Instant>>> iterator = calls.entrySet().iterator();
        while (iterator.hasNext()) {
            var values = iterator.next().getValue();
            while (!values.isEmpty() && !values.peekFirst().plusSeconds(60).isAfter(now)) values.removeFirst();
            if (values.isEmpty()) iterator.remove();
        }
    }
}
