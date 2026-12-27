package com.krikbuzz.live.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/** Process-local feature reservations plus per-model rate limits and cooldowns. */
@Component
public class AiCallBudget {
    private final int maxCallsPerModelPerHour;
    private final Duration cooldown;
    private final Clock clock;
    private final EnumMap<AiProvider.Purpose, Integer> purposeLimits = new EnumMap<>(AiProvider.Purpose.class);
    private final EnumMap<AiProvider.Purpose, State> purposeStates = new EnumMap<>(AiProvider.Purpose.class);
    private final Map<String, State> modelStates = new HashMap<>();

    @Autowired
    public AiCallBudget(@Value("${app.ai.model-max-calls-per-hour:20}") int modelLimit,
                        @Value("${app.ai.commentary-max-calls-per-hour:10}") int commentaryLimit,
                        @Value("${app.ai.ask-max-calls-per-hour:5}") int askLimit,
                        @Value("${app.ai.moderation-max-calls-per-hour:20}") int moderationLimit,
                        @Value("${app.ai.cooldown-seconds:300}") long cooldownSeconds) {
        this(modelLimit, commentaryLimit, askLimit, moderationLimit, Duration.ofSeconds(cooldownSeconds), Clock.systemUTC());
    }

    AiCallBudget(int maxCallsPerHour, Duration cooldown, Clock clock) {
        this(maxCallsPerHour, maxCallsPerHour, maxCallsPerHour, maxCallsPerHour, cooldown, clock);
    }

    AiCallBudget(int modelLimit, int commentaryLimit, int askLimit, int moderationLimit,
                 Duration cooldown, Clock clock) {
        if (modelLimit < 1 || commentaryLimit < 1 || askLimit < 1 || moderationLimit < 1
                || cooldown.isNegative() || cooldown.isZero()) {
            throw new IllegalArgumentException("AI budget limits and cooldown must be positive");
        }
        this.maxCallsPerModelPerHour = modelLimit;
        this.cooldown = cooldown;
        this.clock = clock;
        purposeLimits.put(AiProvider.Purpose.COMMENTARY, commentaryLimit);
        purposeLimits.put(AiProvider.Purpose.ASK, askLimit);
        purposeLimits.put(AiProvider.Purpose.MODERATION, moderationLimit);
        for (AiProvider.Purpose purpose : AiProvider.Purpose.values()) purposeStates.put(purpose, new State());
    }

    /** Compatibility entry point for focused budget tests. */
    public synchronized boolean tryStart() {
        return tryStart(AiProvider.Purpose.ASK, "legacy-model");
    }

    public synchronized boolean tryStart(AiProvider.Purpose purpose, String modelKey) {
        State purposeState = purposeStates.get(purpose);
        State modelState = modelStates.computeIfAbsent(modelKey, ignored -> new State());
        Instant now = clock.instant();
        expire(purposeState, now);
        expire(modelState, now);
        if (purposeState.inFlight != 0 || modelState.inFlight >= 2 || now.isBefore(purposeState.cooldownUntil)
                || now.isBefore(modelState.cooldownUntil)
                || purposeState.starts.size() >= purposeLimits.get(purpose)
                || modelState.starts.size() >= maxCallsPerModelPerHour) return false;
        purposeState.inFlight = 1;
        modelState.inFlight++;
        purposeState.starts.addLast(now);
        modelState.starts.addLast(now);
        return true;
    }

    public synchronized String denialReason(AiProvider.Purpose purpose, String modelKey) {
        State purposeState = purposeStates.get(purpose);
        State modelState = modelStates.computeIfAbsent(modelKey, ignored -> new State());
        Instant now = clock.instant();
        expire(purposeState, now);
        expire(modelState, now);
        if (now.isBefore(modelState.cooldownUntil) || now.isBefore(purposeState.cooldownUntil)) return "cooldown";
        if (purposeState.inFlight != 0 || modelState.inFlight >= 2) return "in_flight";
        if (purposeState.starts.size() >= purposeLimits.get(purpose)) return "feature_limit";
        if (modelState.starts.size() >= maxCallsPerModelPerHour) return "model_limit";
        return "available";
    }

    public synchronized void finish(boolean success) {
        finish(AiProvider.Purpose.ASK, "legacy-model", success, null);
    }

    public synchronized void finish(boolean success, Long retryAfterSeconds) {
        finish(AiProvider.Purpose.ASK, "legacy-model", success, retryAfterSeconds);
    }

    public synchronized void finish(AiProvider.Purpose purpose, String modelKey, boolean success, Long retryAfterSeconds) {
        State purposeState = purposeStates.get(purpose);
        State modelState = modelStates.computeIfAbsent(modelKey, ignored -> new State());
        purposeState.inFlight = Math.max(0, purposeState.inFlight - 1);
        modelState.inFlight = Math.max(0, modelState.inFlight - 1);
        if (success) {
            purposeState.consecutiveFailures = 0;
            modelState.consecutiveFailures = 0;
        } else if (retryAfterSeconds != null) {
            long boundedSeconds = Math.max(1, Math.min(3600, retryAfterSeconds));
            Instant retryAt = clock.instant().plusSeconds(boundedSeconds);
            if (retryAt.isAfter(modelState.cooldownUntil)) modelState.cooldownUntil = retryAt;
            modelState.consecutiveFailures = 0;
        } else if (++modelState.consecutiveFailures >= 3) {
            modelState.cooldownUntil = clock.instant().plus(cooldown);
            modelState.consecutiveFailures = 0;
        }
    }

    public synchronized Long retryAfterSeconds(AiProvider.Purpose purpose, String modelKey) {
        Instant now = clock.instant();
        State purposeState = purposeStates.get(purpose);
        State modelState = modelStates.computeIfAbsent(modelKey, ignored -> new State());
        expire(purposeState, now);
        expire(modelState, now);
        long wait = Math.max(secondsUntil(purposeState.cooldownUntil, now), secondsUntil(modelState.cooldownUntil, now));
        if (purposeState.starts.size() >= purposeLimits.get(purpose)) {
            wait = Math.max(wait, secondsUntil(purposeState.starts.peekFirst().plus(Duration.ofHours(1)), now));
        }
        if (modelState.starts.size() >= maxCallsPerModelPerHour) {
            wait = Math.max(wait, secondsUntil(modelState.starts.peekFirst().plus(Duration.ofHours(1)), now));
        }
        return wait == 0 ? null : Math.min(3600, wait);
    }

    /** Compatibility accessor for focused budget tests. */
    public synchronized Long retryAfterSeconds() {
        return retryAfterSeconds(AiProvider.Purpose.ASK, "legacy-model");
    }

    private void expire(State state, Instant now) {
        while (!state.starts.isEmpty() && !state.starts.peekFirst().plus(Duration.ofHours(1)).isAfter(now)) {
            state.starts.removeFirst();
        }
    }

    private static long secondsUntil(Instant at, Instant now) {
        if (!at.isAfter(now)) return 0;
        return Math.max(1, (Duration.between(now, at).toMillis() + 999) / 1000);
    }

    private static final class State {
        private final ArrayDeque<Instant> starts = new ArrayDeque<>();
        private int inFlight;
        private int consecutiveFailures;
        private Instant cooldownUntil = Instant.MIN;
    }
}
