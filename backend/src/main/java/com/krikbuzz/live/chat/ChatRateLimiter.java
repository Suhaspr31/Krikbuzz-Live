package com.krikbuzz.live.chat;

import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.UUID;

/** Single-instance, bounded rolling-window limiter: five accepted or rejected attempts per user per ten seconds. */
@Component
public class ChatRateLimiter {
    private static final int LIMIT = 5;
    private static final int MAX_TRACKED_USERS = 10_000;
    private static final Duration WINDOW = Duration.ofSeconds(10);
    private final Clock clock;
    private final LinkedHashMap<UUID, ArrayDeque<Instant>> attempts = new LinkedHashMap<>();

    public ChatRateLimiter() { this(Clock.systemUTC()); }
    ChatRateLimiter(Clock clock) { this.clock = clock; }

    public synchronized void acquire(UUID userId) {
        Instant now = clock.instant();
        ArrayDeque<Instant> userAttempts = attempts.get(userId);
        if (userAttempts == null) {
            if (attempts.size() >= MAX_TRACKED_USERS) expireEntries(now);
            if (attempts.size() >= MAX_TRACKED_USERS) throw new ChatExceptions.RateLimited(10);
            userAttempts = new ArrayDeque<>();
        } else {
            while (!userAttempts.isEmpty() && !userAttempts.peekFirst().plus(WINDOW).isAfter(now)) userAttempts.removeFirst();
            attempts.remove(userId);
        }
        if (userAttempts.size() >= LIMIT) {
            long retry = Math.max(1, (Duration.between(now, userAttempts.peekFirst().plus(WINDOW)).toMillis() + 999) / 1000);
            attempts.put(userId, userAttempts);
            throw new ChatExceptions.RateLimited(retry);
        }
        userAttempts.addLast(now);
        attempts.put(userId, userAttempts);
    }

    @Scheduled(fixedDelayString = "${app.chat.cleanup-interval-ms:60000}")
    public synchronized void pruneExpired() {
        expireEntries(clock.instant());
    }

    private void expireEntries(Instant now) {
        Iterator<UUID> iterator = attempts.keySet().iterator();
        while (iterator.hasNext()) {
            ArrayDeque<Instant> userAttempts = attempts.get(iterator.next());
            while (!userAttempts.isEmpty() && !userAttempts.peekFirst().plus(WINDOW).isAfter(now)) userAttempts.removeFirst();
            if (userAttempts.isEmpty()) iterator.remove();
        }
    }

    synchronized int trackedUsers() { return attempts.size(); }
}
