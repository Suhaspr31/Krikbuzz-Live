package com.krikbuzz.live.prediction;

import com.krikbuzz.live.domain.PredictionBucket;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record PredictionRequest(
        @Positive Integer cycle,
        @NotNull @Min(1) @Max(2) Integer innings,
        @NotNull @Min(0) @Max(19) Integer over,
        @NotNull PredictionBucket bucket) { }
