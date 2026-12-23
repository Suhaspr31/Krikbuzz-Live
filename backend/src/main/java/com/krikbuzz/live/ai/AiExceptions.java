package com.krikbuzz.live.ai;

final class AiExceptions {
    private AiExceptions() { }
    static final class InvalidQuestion extends RuntimeException { InvalidQuestion(String message) { super(message); } }
    static final class AskRateLimited extends RuntimeException {
        private final long retryAfter;
        AskRateLimited(long retryAfter) { super("Ask the Match rate limit exceeded"); this.retryAfter = retryAfter; }
        long retryAfter() { return retryAfter; }
    }
}
