package com.krikbuzz.live.chat;

final class ChatExceptions {
    private ChatExceptions() { }
    static final class InvalidMessage extends RuntimeException { InvalidMessage(String message) { super(message); } }
    static final class RejectedMessage extends RuntimeException { RejectedMessage(String message) { super(message); } }
    static final class ModerationUnavailable extends RuntimeException {
        private final long retryAfterSeconds;
        ModerationUnavailable() { this(5L); }
        ModerationUnavailable(Long retryAfterSeconds) {
            super("Chat moderation is temporarily unavailable; retry shortly");
            this.retryAfterSeconds = retryAfterSeconds == null ? 5 : Math.max(1, Math.min(3600, retryAfterSeconds));
        }
        long retryAfterSeconds() { return retryAfterSeconds; }
    }
    static final class RateLimited extends RuntimeException {
        private final long retryAfterSeconds;
        RateLimited(long retryAfterSeconds) { super("Chat rate limit exceeded; retry after " + retryAfterSeconds + " seconds"); this.retryAfterSeconds = retryAfterSeconds; }
        long retryAfterSeconds() { return retryAfterSeconds; }
    }
    static final class ReplayTooLarge extends RuntimeException { ReplayTooLarge() { super("Chat history is too far behind; use REST history then reconnect"); } }
}
