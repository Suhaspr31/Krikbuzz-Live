package com.krikbuzz.live.ai;

import java.time.Instant;
import java.util.UUID;

public record DeliveryContext(UUID deliveryId, long seq, int cycle, int innings, int over, int ball,
                              int totalRuns, int batterRuns, boolean legal, boolean wicket, String dismissal,
                              int legalBallsAfterDelivery, Instant createdAt) {
    public boolean overComplete() { return legal && legalBallsAfterDelivery > 0 && legalBallsAfterDelivery % 6 == 0; }
    public DeliveryFact fact() { return new DeliveryFact(seq, cycle, innings, over, ball, totalRuns, batterRuns, legal, wicket, dismissal); }
}
