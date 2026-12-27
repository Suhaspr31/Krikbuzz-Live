package com.krikbuzz.live.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import jakarta.annotation.PreDestroy;
import java.util.EnumMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Limits provider concurrency and bounds how long application threads wait on a model call. */
@Component
public class AiProviderRunner {
    private final EnumMap<AiProvider.Purpose, ThreadPoolExecutor> executors = new EnumMap<>(AiProvider.Purpose.class);
    private final long timeoutMs;
    public AiProviderRunner(@Value("${app.ai.timeout-ms:5000}") long timeoutMs) {
        if (timeoutMs < 100 || timeoutMs > 15_000) throw new IllegalArgumentException("AI timeout must be between 100 and 15000 ms");
        this.timeoutMs = timeoutMs;
        for (AiProvider.Purpose purpose : AiProvider.Purpose.values()) {
            executors.put(purpose, new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(2), task -> {
                        Thread thread = new Thread(task, "ai-provider-" + purpose.name().toLowerCase(java.util.Locale.ROOT));
                        thread.setDaemon(true);
                        return thread;
                    }, new ThreadPoolExecutor.AbortPolicy()));
        }
    }
    public String call(AiProvider provider, String system, String context) {
        return call(AiProvider.Purpose.ASK, provider, system, context);
    }
    public String call(java.util.function.Supplier<String> generation) {
        return call(AiProvider.Purpose.ASK, generation);
    }
    public String call(AiProvider.Purpose purpose, AiProvider provider, String system, String context) {
        return call(purpose, () -> purpose == AiProvider.Purpose.MODERATION
                ? provider.generateModeration(system, context) : provider.generate(system, context));
    }
    public String call(AiProvider.Purpose purpose, java.util.function.Supplier<String> generation) {
        Future<String> future = executors.get(purpose).submit(generation::get);
        try { return future.get(timeoutMs, TimeUnit.MILLISECONDS); }
        catch (java.util.concurrent.TimeoutException timeout) { future.cancel(true); throw new ProviderFailure("timeout", timeout); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); future.cancel(true); throw new ProviderFailure("interrupted", interrupted); }
        catch (ExecutionException failure) {
            Throwable cause = failure.getCause();
            Long retryAfter = cause instanceof GroqProvider.GroqRateLimitedException limited ? limited.retryAfterSeconds() : null;
            throw new ProviderFailure(classify(cause), cause, retryAfter);
        }
        catch (java.util.concurrent.RejectedExecutionException rejected) { throw new ProviderFailure("busy", rejected); }
    }
    private String classify(Throwable error) {
        if (error instanceof GroqProvider.GroqRateLimitedException) return "quota";
        if (error instanceof GroqProvider.GroqResponseException) return "invalid_response";
        if (error instanceof GroqProvider.GroqHttpException response) {
            if (response.status() == 401 || response.status() == 403) return "authentication";
            return response.status() >= 500 ? "provider_unavailable" : "provider_http";
        }
        String type = error == null ? "provider" : error.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
        String text = error == null || error.getMessage() == null ? "" : error.getMessage().toLowerCase(java.util.Locale.ROOT);
        if (type.contains("rate") || type.contains("quota") || text.contains("quota") || text.contains("429")) return "quota";
        if (type.contains("timeout") || text.contains("timeout")) return "timeout";
        return "provider_error";
    }
    @PreDestroy public void stop() { executors.values().forEach(ThreadPoolExecutor::shutdownNow); }
    public static final class ProviderFailure extends RuntimeException {
        private final String code;
        private final Long retryAfterSeconds;
        ProviderFailure(String code, Throwable cause) { this(code, cause, null); }
        ProviderFailure(String code, Throwable cause, Long retryAfterSeconds) { super(code, cause); this.code = code; this.retryAfterSeconds = retryAfterSeconds; }
        public String code() { return code; }
        public Long retryAfterSeconds() { return retryAfterSeconds; }
    }
}
