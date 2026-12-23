package com.krikbuzz.live.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;

/** Process-local rolling request budget, one concurrent model call, and a failure cooldown. */
@Component
public class AiCallBudget {
    private final int maxCallsPerHour;
    private final Duration cooldown;
    private final Clock clock;
    private final ArrayDeque<Instant> starts = new ArrayDeque<>();
    private int inFlight;
    private int consecutiveFailures;
    private Instant cooldownUntil = Instant.MIN;

    @Autowired
    public AiCallBudget(@Value("${app.ai.max-calls-per-hour:20}") int maxCallsPerHour,
                        @Value("${app.ai.cooldown-seconds:300}") long cooldownSeconds) {
        this(maxCallsPerHour, Duration.ofSeconds(cooldownSeconds), Clock.systemUTC());
    }

    AiCallBudget(int maxCallsPerHour, Duration cooldown, Clock clock) {
        if (maxCallsPerHour < 1 || cooldown.isNegative() || cooldown.isZero()) throw new IllegalArgumentException("AI budget must be positive");
        this.maxCallsPerHour = maxCallsPerHour; this.cooldown = cooldown; this.clock = clock;
    }

    public synchronized boolean tryStart() {
        Instant now = clock.instant();
        while (!starts.isEmpty() && !starts.peekFirst().plus(Duration.ofHours(1)).isAfter(now)) starts.removeFirst();
        if (inFlight != 0 || now.isBefore(cooldownUntil) || starts.size() >= maxCallsPerHour) return false;
        inFlight = 1;
        starts.addLast(now);
        return true;
    }

    public synchronized void finish(boolean success) {
        inFlight = 0;
        if (success) consecutiveFailures = 0;
        else if (++consecutiveFailures >= 3) { cooldownUntil = clock.instant().plus(cooldown); consecutiveFailures = 0; }
    }
}
