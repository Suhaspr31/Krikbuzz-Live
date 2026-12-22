package com.krikbuzz.live.scoring;
public record ScoreState(int runs, short wickets, int legalBalls, short strikerSlot, short nonStrikerSlot, short nextBatterSlot) {
    public ScoreState {
        if (runs < 0 || wickets < 0 || wickets > 10 || legalBalls < 0 || strikerSlot < 0 || nonStrikerSlot < 0 || nextBatterSlot < 0 || strikerSlot == nonStrikerSlot) throw new IllegalArgumentException("Invalid innings state");
    }
}
