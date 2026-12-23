package com.krikbuzz.live.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Limits provider concurrency and bounds how long application threads wait on a model call. */
@Component
public class AiProviderRunner {
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(2), task -> { Thread thread = new Thread(task, "ai-provider-call"); thread.setDaemon(true); return thread; },
            new ThreadPoolExecutor.AbortPolicy());
    private final long timeoutMs;
    public AiProviderRunner(@Value("${app.ai.timeout-ms:5000}") long timeoutMs) {
        if (timeoutMs < 100 || timeoutMs > 15_000) throw new IllegalArgumentException("AI timeout must be between 100 and 15000 ms");
        this.timeoutMs = timeoutMs;
    }
    public String call(AiProvider provider, String system, String context) {
        Future<String> future = executor.submit(() -> provider.generate(system, context));
        try { return future.get(timeoutMs, TimeUnit.MILLISECONDS); }
        catch (java.util.concurrent.TimeoutException timeout) { future.cancel(true); throw new ProviderFailure("timeout", timeout); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); future.cancel(true); throw new ProviderFailure("interrupted", interrupted); }
        catch (ExecutionException failure) { throw new ProviderFailure(classify(failure.getCause()), failure.getCause()); }
        catch (java.util.concurrent.RejectedExecutionException rejected) { throw new ProviderFailure("busy", rejected); }
    }
    private String classify(Throwable error) {
        String type = error == null ? "provider" : error.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
        String text = error == null || error.getMessage() == null ? "" : error.getMessage().toLowerCase(java.util.Locale.ROOT);
        if (type.contains("rate") || type.contains("quota") || text.contains("quota") || text.contains("429")) return "quota";
        if (type.contains("timeout") || text.contains("timeout")) return "timeout";
        return "provider_error";
    }
    @PreDestroy public void stop() { executor.shutdownNow(); }
    public static final class ProviderFailure extends RuntimeException {
        private final String code;
        ProviderFailure(String code, Throwable cause) { super(code, cause); this.code = code; }
        public String code() { return code; }
    }
}
