package com.krikbuzz.live.scoring;
public record ScoringResult(ScoreState state, short totalRuns, boolean legalDelivery, boolean inningsComplete, boolean chaseComplete) { }
