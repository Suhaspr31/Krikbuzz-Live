package com.krikbuzz.live.scoring;
import org.springframework.stereotype.Component;
@Component
public class CricketScoringEngine {
    public ScoringResult apply(ScoreState current, DeliveryOutcome outcome, boolean secondInnings, int target) {
        outcome.validate();
        short wickets = current.wickets(), striker = current.strikerSlot(), nonStriker = current.nonStrikerSlot(), next = current.nextBatterSlot();
        if (outcome.wicket()) {
            wickets++;
            if (outcome.dismissedPosition() == BatterPosition.STRIKER) striker = next++;
            else nonStriker = next++;
        }
        if ((outcome.rotationRuns() & 1) == 1) { short swap = striker; striker = nonStriker; nonStriker = swap; }
        int legalBalls = current.legalBalls() + (outcome.legal() ? 1 : 0);
        if (outcome.legal() && legalBalls > 0 && legalBalls % 6 == 0) { short swap = striker; striker = nonStriker; nonStriker = swap; }
        int runs = current.runs() + outcome.totalRuns();
        boolean chaseComplete = secondInnings && target > 0 && runs >= target;
        boolean complete = wickets >= 10 || legalBalls >= 120 || chaseComplete;
        return new ScoringResult(new ScoreState(runs, wickets, legalBalls, striker, nonStriker, next), outcome.totalRuns(), outcome.legal(), complete, chaseComplete);
    }
}
