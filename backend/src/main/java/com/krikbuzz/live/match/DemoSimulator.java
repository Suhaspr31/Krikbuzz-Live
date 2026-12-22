package com.krikbuzz.live.match;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;

@Component
@ConditionalOnProperty(prefix="demo.simulator",name="enabled",havingValue="true",matchIfMissing=true)
public class DemoSimulator {
    private final MatchScoringService scoring;
    public DemoSimulator(MatchScoringService scoring,@Value("${demo.simulator.interval-ms:1500}") long interval){
        if(interval<100||interval>3000) throw new IllegalArgumentException("demo.simulator.interval-ms must be between 100 and 3000");
        this.scoring=scoring;
    }
    @Scheduled(fixedDelayString="${demo.simulator.interval-ms:1500}")
    public void tick(){scoring.simulate("demo",true);}
}
