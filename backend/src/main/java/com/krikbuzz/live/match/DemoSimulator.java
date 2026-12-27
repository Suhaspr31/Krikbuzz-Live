package com.krikbuzz.live.match;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.krikbuzz.live.prediction.PredictionWindowService;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

@Component
@ConditionalOnProperty(prefix="demo.simulator",name="enabled",havingValue="true",matchIfMissing=true)
public class DemoSimulator {
    private static final Logger log = LoggerFactory.getLogger(DemoSimulator.class);
    private final MatchScoringService scoring;
    private final DemoMatchBootstrap bootstrap;
    private final PredictionWindowService predictionWindows;
    private final AtomicLong successfulDeliveries = new AtomicLong();
    private final AtomicReference<RuntimeException> lastFailure = new AtomicReference<>();
    private volatile int consecutiveStorageFailures;
    private volatile Instant retryAfter = Instant.MIN;
    public DemoSimulator(MatchScoringService scoring, DemoMatchBootstrap bootstrap, PredictionWindowService predictionWindows,
                         @Value("${demo.simulator.interval-ms:1500}") long interval){
        if(interval<100||interval>3000) throw new IllegalArgumentException("demo.simulator.interval-ms must be between 100 and 3000");
        this.scoring=scoring; this.bootstrap=bootstrap; this.predictionWindows=predictionWindows;
    }
    @Scheduled(fixedDelayString="${demo.simulator.interval-ms:1500}")
    public void tick(){
        if (!bootstrap.isComplete()) return;
        if (Instant.now().isBefore(retryAfter)) return;
        try {
            if (predictionWindows.current("demo").open()) {
                clearStorageFailure();
                return;
            }
            Optional<MatchScoringService.BallView> delivery = scoring.simulate("demo",true);
            delivery.ifPresent(ignored -> successfulDeliveries.incrementAndGet());
            clearStorageFailure();
        } catch (DataAccessException unavailable) {
            if (!(unavailable instanceof DataAccessResourceFailureException)
                    && !(unavailable instanceof TransientDataAccessException)) throw unavailable;
            int attempt = Math.min(++consecutiveStorageFailures, 5);
            long delaySeconds = retryDelaySeconds(attempt);
            retryAfter = Instant.now().plusSeconds(delaySeconds);
            lastFailure.set(unavailable);
            log.warn("Demo simulator storage unavailable; retrying in {} seconds (attempt {})", delaySeconds, attempt);
        } catch (RuntimeException failure) {
            lastFailure.set(failure);
            throw failure;
        }
    }
    private void clearStorageFailure() {
        consecutiveStorageFailures = 0;
        retryAfter = Instant.MIN;
        lastFailure.set(null);
    }
    static long retryDelaySeconds(int attempt) {
        if (attempt < 1) return 0;
        return Math.min(3L << (Math.min(attempt, 5) - 1), 30L);
    }
    public long successfulDeliveryCount() { return successfulDeliveries.get(); }
    public Optional<RuntimeException> lastFailure() { return Optional.ofNullable(lastFailure.get()); }
}
