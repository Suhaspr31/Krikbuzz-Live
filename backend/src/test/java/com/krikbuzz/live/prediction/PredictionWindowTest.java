package com.krikbuzz.live.prediction;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PredictionWindowTest {
    @Test void deadlineIsOpenImmediatelyBeforeAndClosedAtOrAfterBoundary() {
        Instant closesAt = Instant.parse("2026-12-27T12:00:18Z");
        assertThat(PredictionWindowService.isOpenAt(closesAt.minusNanos(1), closesAt)).isTrue();
        assertThat(PredictionWindowService.isOpenAt(closesAt, closesAt)).isFalse();
        assertThat(PredictionWindowService.isOpenAt(closesAt.plusSeconds(1), closesAt)).isFalse();
    }

    @Test void twelveSecondProductionWindowIsAcceptedAndShorterWindowsAreRejected() {
        assertThatCode(() -> PredictionWindowService.validateWindowSeconds(12))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> PredictionWindowService.validateWindowSeconds(11))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
