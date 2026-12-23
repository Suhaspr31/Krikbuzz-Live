package com.krikbuzz.live.prediction;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class PredictionSettlementReconciler implements ApplicationRunner {
    private final PredictionSettlementService settlement;
    public PredictionSettlementReconciler(PredictionSettlementService settlement) { this.settlement = settlement; }
    @Override public void run(ApplicationArguments args) { settlement.reconcileUnfinished(); }
}
