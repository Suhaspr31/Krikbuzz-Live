package com.krikbuzz.live.ai;

/** Narrow provider port. Application services own grounding, limits and safety checks. */
public interface AiProvider {
    String generate(String systemInstruction, String factualContext);
}
