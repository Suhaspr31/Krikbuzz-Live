package com.krikbuzz.live.ai;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class DeterministicAiTest {
    @Test void currentBatterQuestionsUseOnlyAuthoritativeSnapshotSlotsAndDeclineMissingNames() {
        DeterministicMatchAnswers answers = new DeterministicMatchAnswers();
        MatchSnapshot known = new MatchSnapshot("demo", "LIVE", "River Club", "Hill Club", 1, 1,
                "River Club", "Asha Rao", "Mira Das", 42, 1, 36, new BigDecimal("7.00"), null,
                12, Instant.EPOCH, List.of());
        assertThat(answers.answer(known, "Who is the current striker?"))
                .hasValue("The current striker is Asha Rao.");
        assertThat(answers.answer(known, "Who is currently on strike?"))
                .hasValue("The current striker is Asha Rao.");
        assertThat(answers.answer(known, "Who is on strike?"))
                .hasValue("The current striker is Asha Rao.");
        assertThat(answers.answer(known, "Who is currently batting?"))
                .hasValue("The current striker is Asha Rao; the non-striker is Mira Das.");
        assertThat(answers.answer(known, "Who are the current batters?"))
                .hasValue("The current striker is Asha Rao; the non-striker is Mira Das.");
        assertThat(answers.answer(known, "Who is the non-striker?"))
                .hasValue("The current striker is Asha Rao; the non-striker is Mira Das.");
        assertThat(answers.answer(known, "Who are the current batters at the crease?"))
                .hasValue("The current striker is Asha Rao; the non-striker is Mira Das.");
        assertThat(answers.answer(snapshot(), "Who is the current striker?"))
                .hasValue("The stored match snapshot does not identify the current striker.");
    }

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

    @Test void historicalOverQuestionsUseUserFacingOneBasedNumbersAndOnlyCurrentInningsFacts() {
        MatchSnapshot snapshot = tenOverSnapshot();
        assertThat(answers.answer(snapshot, "How many runs were scored in over 5?"))
                .hasValue("Over 5 has 12 total team runs recorded.");
        assertThat(answers.answer(snapshot, "How many wickets fell in the 8th over?"))
                .hasValue("2 wickets fell in over 8.");
        assertThat(answers.answer(snapshot, "What happened in the 10th over?"))
                .hasValueSatisfying(answer -> assertThat(answer).contains("Over 10:", "6 runs", "1 wicket", "1, W, 1"));
        assertThat(answers.answer(snapshot, "What was the score after over 10?"))
                .hasValue("River Club were 66 for 3 after over 10.");
        assertThat(answers.answer(snapshot, "What happened in the previous over?"))
                .hasValueSatisfying(answer -> assertThat(answer).contains("Over 10:", "6 runs"));
        assertThat(answers.answer(snapshot, "What happened on the last ball?"))
                .hasValueSatisfying(answer -> assertThat(answer).contains("delivery 6 of over 10"));
        assertThat(answers.answer(snapshot, "What happened in the 11th over?"))
                .hasValue("No deliveries are recorded for over 11 in the current innings.");
        assertThat(answers.answer(snapshot, "How many runs were scored in over 0?"))
                .hasValue("Overs are numbered from 1 in questions; over 0 is not a valid user-facing over.");
    }

    private MatchSnapshot snapshot() {
        return new MatchSnapshot("demo", "LIVE", "River Club", "Hill Club", 1, 1, "River Club", 42, 1,
                36, new BigDecimal("7.00"), null, 12, Instant.EPOCH, List.of(
                new DeliveryFact(11, 1, 1, 1, 1, 0, 0, true, false, null),
                new DeliveryFact(12, 1, 1, 1, 2, 10, 4, true, false, null)));
    }

    private MatchSnapshot tenOverSnapshot() {
        java.util.ArrayList<DeliveryFact> deliveries = new java.util.ArrayList<>();
        long seq = 1;
        for (int over = 0; over < 10; over++) {
            for (int ball = 1; ball <= 6; ball++) {
                int runs = over == 4 ? 2 : 1;
                boolean wicket = over == 7 && (ball == 2 || ball == 5) || over == 9 && ball == 2;
                deliveries.add(new DeliveryFact(seq++, 2, 1, over, ball, runs, runs, true, wicket, wicket ? "BOWLED" : null));
            }
        }
        return new MatchSnapshot("demo", "LIVE", "River Club", "Hill Club", 2, 1, "River Club", 66, 3,
                60, new BigDecimal("6.60"), null, 60, Instant.EPOCH, deliveries);
    }
}
