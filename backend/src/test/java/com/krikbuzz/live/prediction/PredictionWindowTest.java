package com.krikbuzz.live.prediction;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PredictionWindowTest {
    @Test void upcomingOverIsCurrentBeforeItsFirstDeliveryAndAdvancesOnceItStarts() {
        assertThat(PredictionWindowService.upcomingOver(0, false)).isZero();
        assertThat(PredictionWindowService.upcomingOver(1, true)).isEqualTo(1);
        assertThat(PredictionWindowService.upcomingOver(5, true)).isEqualTo(1);
        assertThat(PredictionWindowService.upcomingOver(6, false)).isEqualTo(1);
        assertThat(PredictionWindowService.upcomingOver(6, true)).isEqualTo(2);
    }

    @Test void negativeLegalBallCountIsRejected() {
        assertThatThrownBy(() -> PredictionWindowService.upcomingOver(-1, false))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
