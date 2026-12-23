package com.krikbuzz.live.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum PredictionBucket {
    RUNS_0_5("0-5"), RUNS_6_10("6-10"), RUNS_11_PLUS("11+");

    private final String value;
    PredictionBucket(String value) { this.value = value; }

    @JsonValue public String value() { return value; }

    @JsonCreator
    public static PredictionBucket fromValue(String value) {
        for (PredictionBucket bucket : values()) if (bucket.value.equals(value)) return bucket;
        throw new IllegalArgumentException("bucket must be one of 0-5, 6-10 or 11+");
    }

    public int pointsFor(PredictionBucket actual) {
        if (this == actual) return 10;
        return Math.abs(ordinal() - actual.ordinal()) == 1 ? 3 : 0;
    }

    public static PredictionBucket forRuns(int runs) {
        if (runs < 0) throw new IllegalArgumentException("runs cannot be negative");
        if (runs <= 5) return RUNS_0_5;
        if (runs <= 10) return RUNS_6_10;
        return RUNS_11_PLUS;
    }
}
