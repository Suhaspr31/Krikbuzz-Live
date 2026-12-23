package com.krikbuzz.live.prediction;

import com.krikbuzz.live.domain.PredictionBucket;
import com.krikbuzz.live.domain.PredictionState;
import java.time.Instant;
import java.util.UUID;

public record PredictionResponse(UUID id, String matchId, int cycle, int innings, int over,
                                 PredictionBucket bucket, Instant createdAt, PredictionState state,
                                 Short points, PredictionBucket actualBucket) { }
