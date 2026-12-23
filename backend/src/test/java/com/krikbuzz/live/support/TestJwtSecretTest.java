package com.krikbuzz.live.support;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class TestJwtSecretTest {
    @Test
    void createsAStablePerJvm256BitKeyForTestContexts() {
        String key = TestJwtSecret.base64();

        assertThat(Base64.getDecoder().decode(key)).hasSize(32);
        assertThat(TestJwtSecret.base64()).isEqualTo(key);
    }
}
