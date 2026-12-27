package com.krikbuzz.live.prediction;

import java.time.Instant;

public record PredictionWindow(String matchId, int cycle, int innings, int over, Instant opensAt,
                               Instant closesAt, boolean open, long secondsRemaining, String status) { }
