package com.krikbuzz.live.ai;

/** Narrow provider port. Application services own grounding, limits and safety checks. */
public interface AiProvider {
    enum Purpose { COMMENTARY, ASK, MODERATION }

    String generate(String systemInstruction, String factualContext);

    /** A provider model key for applying rate limits and cooldowns per actual model. */
    default String rateLimitKey(Purpose purpose) {
        return getClass().getName() + ":" + purpose.name();
    }

    default String generateModeration(String systemInstruction, String untrustedMessage) {
        return generate(systemInstruction, untrustedMessage);
    }
}
