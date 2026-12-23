package com.krikbuzz.live.ai;

public record DeliveryFact(long seq, int cycle, int innings, int over, int ball,
                           int totalRuns, int batterRuns, boolean legal, boolean wicket, String dismissal) { }
