package com.krikbuzz.live.match;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SimulatorRetryBackoffTest {
    @Test void storageRetryDelayGrowsAndCapsWithoutBusyPolling() {
        assertThat(DemoSimulator.retryDelaySeconds(0)).isZero();
        assertThat(DemoSimulator.retryDelaySeconds(1)).isEqualTo(3);
        assertThat(DemoSimulator.retryDelaySeconds(2)).isEqualTo(6);
        assertThat(DemoSimulator.retryDelaySeconds(3)).isEqualTo(12);
        assertThat(DemoSimulator.retryDelaySeconds(4)).isEqualTo(24);
        assertThat(DemoSimulator.retryDelaySeconds(5)).isEqualTo(30);
        assertThat(DemoSimulator.retryDelaySeconds(20)).isEqualTo(30);
    }
}
