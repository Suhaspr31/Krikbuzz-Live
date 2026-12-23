package com.krikbuzz.live.chat;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatRateLimiterTest {
    @Test void allowsFiveAttemptsInRollingWindowAndReturnsRetryAfterForSixth() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        ChatRateLimiter limiter = new ChatRateLimiter(clock);
        UUID user = UUID.randomUUID();
        for (int i = 0; i < 5; i++) limiter.acquire(user);
        assertThatThrownBy(() -> limiter.acquire(user)).isInstanceOf(ChatExceptions.RateLimited.class)
                .satisfies(error -> assertThat(((ChatExceptions.RateLimited) error).retryAfterSeconds()).isEqualTo(10));
        clock.advanceSeconds(10);
        limiter.acquire(user);
    }

    @Test void expiresIdleUsersAndBoundsTrackedUserState() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        ChatRateLimiter limiter = new ChatRateLimiter(clock);
        limiter.acquire(UUID.randomUUID());
        clock.advanceSeconds(11);
        limiter.pruneExpired();
        assertThat(limiter.trackedUsers()).isZero();
        for (int i = 0; i < 10_000; i++) limiter.acquire(UUID.randomUUID());
        assertThat(limiter.trackedUsers()).isEqualTo(10_000);
        assertThatThrownBy(() -> limiter.acquire(UUID.randomUUID())).isInstanceOf(ChatExceptions.RateLimited.class);
        clock.advanceSeconds(11);
        limiter.pruneExpired();
        limiter.acquire(UUID.randomUUID());
        assertThat(limiter.trackedUsers()).isEqualTo(1);
    }

    @Test void concurrentAttemptsCannotExceedTheWindowLimit() throws Exception {
        ChatRateLimiter limiter = new ChatRateLimiter(Clock.systemUTC());
        UUID user = UUID.randomUUID();
        CyclicBarrier start = new CyclicBarrier(20);
        AtomicInteger accepted = new AtomicInteger();
        var pool = Executors.newFixedThreadPool(20);
        try {
            var futures = java.util.stream.IntStream.range(0, 20).mapToObj(index -> pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                try { limiter.acquire(user); accepted.incrementAndGet(); }
                catch (ChatExceptions.RateLimited ignored) { }
                return true;
            })).toList();
            for (var future : futures) future.get(5, TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        assertThat(accepted).hasValue(5);
    }

    private static final class MutableClock extends Clock {
        private Instant instant;
        private MutableClock(Instant instant) { this.instant = instant; }
        private void advanceSeconds(long seconds) { instant = instant.plusSeconds(seconds); }
        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return instant; }
    }
}
