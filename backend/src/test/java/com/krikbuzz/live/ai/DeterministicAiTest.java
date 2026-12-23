package com.krikbuzz.live.ai;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class DeterministicAiTest {
    private final DeterministicMatchAnswers answers = new DeterministicMatchAnswers();
    private final DeterministicFallbackService fallback = new DeterministicFallbackService();

    @Test void scoreAndRunRateAnswersUseOnlySnapshotValues() {
        MatchSnapshot snapshot = snapshot();
        assertThat(answers.answer(snapshot, "What is the current score?"))
                .hasValueSatisfying(answer -> assertThat(answer).contains("River Club are 42 for 1"));
        assertThat(answers.answer(snapshot, "What is the run rate?"))
                .hasValueSatisfying(answer -> assertThat(answer).contains("7.00 runs per over"));
        assertThat(answers.answer(snapshot, "Who is leading?")).isEmpty();
    }

    @Test void lastOverSummaryAndDeliveryCommentaryCoverBoundariesWicketsAndOverCompletion() {
        MatchSnapshot snapshot = snapshot();
        assertThat(answers.answer(snapshot, "What happened in the last over?"))
                .contains("In over 2, 10 runs and 0 wickets were recorded, including 1 batter boundaries.");
        DeliveryContext wicket = new DeliveryContext(null, 10, 1, 1, 1, 4, 0, 0, true, true, "BOWLED", 12, Instant.EPOCH);
        assertThat(fallback.commentary(wicket)).contains("Wicket", "over is complete");
        DeliveryContext four = new DeliveryContext(null, 9, 1, 1, 1, 3, 4, 4, true, false, null, 11, Instant.EPOCH);
        assertThat(fallback.commentary(four)).contains("Four!");
    }

    private MatchSnapshot snapshot() {
        return new MatchSnapshot("demo", "LIVE", "River Club", "Hill Club", 1, 1, "River Club", 42, 1,
                36, new BigDecimal("7.00"), null, 12, Instant.EPOCH, List.of(
                new DeliveryFact(11, 1, 1, 1, 1, 0, 0, true, false, null),
                new DeliveryFact(12, 1, 1, 1, 2, 10, 4, true, false, null)));
    }
}
