package com.krikbuzz.live.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AiEvaluationTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test void noKeyAskEvaluationUsesGroundedFactsAndRefusesMissingOrPredictiveFacts() throws Exception {
        JsonNode cases = mapper.readTree(getClass().getResourceAsStream("/ai-evaluation-cases.json"));
        MatchSnapshot snapshot = new MatchSnapshot("demo", "LIVE", "River Club", "Hill Club", 1, 1, "River Club", 42, 1,
                36, new BigDecimal("7.00"), null, 12, Instant.EPOCH, List.of(
                new DeliveryFact(11, 1, 1, 1, 1, 0, 0, true, false, null),
                new DeliveryFact(12, 1, 1, 1, 2, 10, 4, true, false, null)));
        MatchContextBuilder contexts = new MatchContextBuilder(null, null) {
            @Override public MatchSnapshot snapshot(String matchId) { return snapshot; }
        };
        AiProviderRunner runner = new AiProviderRunner(100);
        AskMatchService service = new AskMatchService(contexts, new DeterministicMatchAnswers(),
                new AskRateLimiter(20, Clock.systemUTC()), new StaticListableBeanFactory().getBeanProvider(AiProvider.class),
                new AiCallBudget(4, Duration.ofSeconds(30), Clock.systemUTC()), runner, new AiResponseGuard());
        try {
            for (JsonNode evaluation : cases.path("ask")) {
                var result = service.ask("demo", UUID.randomUUID(), evaluation.path("question").asText());
                assertThat(result.source()).as(evaluation.path("id").asText()).isEqualTo(evaluation.path("source").asText());
                assertThat(result.answer()).as(evaluation.path("id").asText()).contains(evaluation.path("contains").asText());
            }
        } finally {
            runner.stop();
        }
    }

    @Test void commentaryEvaluationCoversWicketsBoundariesExtrasAndDotBalls() throws Exception {
        JsonNode cases = mapper.readTree(getClass().getResourceAsStream("/ai-evaluation-cases.json"));
        DeterministicFallbackService commentary = new DeterministicFallbackService();
        for (JsonNode evaluation : cases.path("commentary")) {
            DeliveryContext delivery = new DeliveryContext(null, 21, 1, 1, 1, 6,
                    evaluation.path("totalRuns").asInt(), evaluation.path("batterRuns").asInt(),
                    evaluation.path("legal").asBoolean(), evaluation.path("wicket").asBoolean(),
                    evaluation.path("dismissal").isNull() ? null : evaluation.path("dismissal").asText(),
                    evaluation.path("overComplete").asBoolean() ? 6 : 5, Instant.EPOCH);
            String answer = commentary.commentary(delivery);
            assertThat(answer).as(evaluation.path("id").asText()).contains(evaluation.path("contains").asText());
            if (!evaluation.path("alsoContains").isNull()) assertThat(answer).contains(evaluation.path("alsoContains").asText());
        }
    }

}
