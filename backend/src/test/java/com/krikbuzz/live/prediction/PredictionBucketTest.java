package com.krikbuzz.live.prediction;

import com.krikbuzz.live.domain.PredictionBucket;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PredictionBucketTest {
    @Test void mapsRunBoundariesAndExtrasToAuthoritativeBuckets() {
        assertThat(PredictionBucket.forRuns(0)).isEqualTo(PredictionBucket.RUNS_0_5);
        assertThat(PredictionBucket.forRuns(5)).isEqualTo(PredictionBucket.RUNS_0_5);
        assertThat(PredictionBucket.forRuns(6)).isEqualTo(PredictionBucket.RUNS_6_10);
        assertThat(PredictionBucket.forRuns(10)).isEqualTo(PredictionBucket.RUNS_6_10);
        assertThat(PredictionBucket.forRuns(11)).isEqualTo(PredictionBucket.RUNS_11_PLUS);
        assertThatThrownBy(() -> PredictionBucket.forRuns(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void appliesSrsPointsForExactAdjacentAndWrongBuckets() {
        assertThat(PredictionBucket.RUNS_0_5.pointsFor(PredictionBucket.RUNS_0_5)).isEqualTo(10);
        assertThat(PredictionBucket.RUNS_0_5.pointsFor(PredictionBucket.RUNS_6_10)).isEqualTo(3);
        assertThat(PredictionBucket.RUNS_0_5.pointsFor(PredictionBucket.RUNS_11_PLUS)).isZero();
        assertThat(PredictionBucket.RUNS_11_PLUS.pointsFor(PredictionBucket.RUNS_6_10)).isEqualTo(3);
    }
}
