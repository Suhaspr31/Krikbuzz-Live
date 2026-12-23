package com.krikbuzz.live.match;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

@Component
@ConditionalOnProperty(prefix="demo.simulator",name="enabled",havingValue="true",matchIfMissing=true)
public class DemoSimulator {
    private final MatchScoringService scoring;
    private final DemoMatchBootstrap bootstrap;
    private final AtomicLong successfulDeliveries = new AtomicLong();
    private final AtomicReference<RuntimeException> lastFailure = new AtomicReference<>();
    public DemoSimulator(MatchScoringService scoring, DemoMatchBootstrap bootstrap, @Value("${demo.simulator.interval-ms:1500}") long interval){
        if(interval<100||interval>3000) throw new IllegalArgumentException("demo.simulator.interval-ms must be between 100 and 3000");
        this.scoring=scoring; this.bootstrap=bootstrap;
    }
    @Scheduled(fixedDelayString="${demo.simulator.interval-ms:1500}")
    public void tick(){
        if (!bootstrap.isComplete()) return;
        try {
            Optional<MatchScoringService.BallView> delivery = scoring.simulate("demo",true);
            delivery.ifPresent(ignored -> successfulDeliveries.incrementAndGet());
        } catch (RuntimeException failure) {
            lastFailure.set(failure);
            throw failure;
        }
    }
    public long successfulDeliveryCount() { return successfulDeliveries.get(); }
    public Optional<RuntimeException> lastFailure() { return Optional.ofNullable(lastFailure.get()); }
}
