package com.krikbuzz.live.realtime;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxRetryBackoffTest {
    @Test void databaseRetryDelayCapsAtThirtySeconds(){
        assertThat(OutboxDispatcher.retryDelaySeconds(1)).isEqualTo(3);
        assertThat(OutboxDispatcher.retryDelaySeconds(2)).isEqualTo(6);
        assertThat(OutboxDispatcher.retryDelaySeconds(3)).isEqualTo(12);
        assertThat(OutboxDispatcher.retryDelaySeconds(4)).isEqualTo(24);
        assertThat(OutboxDispatcher.retryDelaySeconds(5)).isEqualTo(30);
        assertThat(OutboxDispatcher.retryDelaySeconds(50)).isEqualTo(30);
    }
}
