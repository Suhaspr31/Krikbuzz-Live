package com.krikbuzz.live.domain;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
@Converter(autoApply = true)
public class PredictionBucketConverter implements AttributeConverter<PredictionBucket, String> {
    @Override public String convertToDatabaseColumn(PredictionBucket value) {
        if (value == null) return null;
        return switch (value) { case RUNS_0_5 -> "0-5"; case RUNS_6_10 -> "6-10"; case RUNS_11_PLUS -> "11+"; };
    }
    @Override public PredictionBucket convertToEntityAttribute(String value) {
        if (value == null) return null;
        return switch (value) { case "0-5" -> PredictionBucket.RUNS_0_5; case "6-10" -> PredictionBucket.RUNS_6_10; case "11+" -> PredictionBucket.RUNS_11_PLUS; default -> throw new IllegalArgumentException("Unknown prediction bucket: " + value); };
    }
}
