package com.krikbuzz.live.prediction;

import java.math.BigDecimal;
import java.util.UUID;

public record LeaderboardMeResponse(String matchId, UUID userId, Long rank, int points,
                                    long predictionCount, long settledCount, long correctPredictions,
                                    BigDecimal accuracyPercent) { }
