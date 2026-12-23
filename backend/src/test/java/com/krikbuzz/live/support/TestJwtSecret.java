package com.krikbuzz.live.support;

import java.security.SecureRandom;
import java.util.Base64;

/** A per-test-JVM signing key for automated contexts. It is never packaged with the application. */
public final class TestJwtSecret {
    private static final String BASE64 = generate();

    private TestJwtSecret() { }

    public static String base64() { return BASE64; }

    private static String generate() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
}