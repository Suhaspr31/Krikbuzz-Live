package com.krikbuzz.live.prediction;

import java.math.BigDecimal;
import java.util.UUID;

public record LeaderboardEntry(long rank, UUID userId, String name, int points,
                               long predictionCount, long settledCount, long correctPredictions,
                               BigDecimal accuracyPercent) { }
