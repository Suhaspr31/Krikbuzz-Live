package com.krikbuzz.live.ai;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Component
public class AiCommentaryCoordinator {
    private static final Logger log = LoggerFactory.getLogger(AiCommentaryCoordinator.class);
    private final AiCommentaryStore store;
    private final AiCommentaryProcessor processor;
    private final boolean enabled;
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();
    private final ThreadPoolExecutor executor;
    public AiCommentaryCoordinator(AiCommentaryStore store, AiCommentaryProcessor processor,
                                   @Value("${app.ai.commentary-enabled:true}") boolean enabled,
                                   @Value("${app.ai.queue-capacity:32}") int queueCapacity) {
        if (queueCapacity < 1 || queueCapacity > 256) throw new IllegalArgumentException("AI queue capacity must be between 1 and 256");
        this.store = store; this.processor = processor; this.enabled = enabled;
        this.executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(queueCapacity),
                task -> { Thread thread = new Thread(task, "ai-commentary-"); thread.setDaemon(false); return thread; },
                new ThreadPoolExecutor.AbortPolicy());
    }
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void committed(DeliveryCommittedEvent event) {
        if (!enabled) return;
        try { if (store.ensurePending(event.deliveryId())) dispatch(event.deliveryId()); }
        catch (RuntimeException failure) { log.warn("Unable to queue commentary for committed delivery {}", event.deliveryId(), failure); }
    }
    @EventListener(ApplicationReadyEvent.class)
    public void recoverOnStartup() { recoverPending(); }
    @Scheduled(fixedDelayString = "${app.ai.recovery-interval-ms:30000}", initialDelayString = "${app.ai.recovery-initial-delay-ms:10000}")
    public void recoverPending() {
        if (!enabled) return;
        try { store.pending(256).forEach(this::dispatch); }
        catch (RuntimeException failure) { log.warn("Unable to scan pending commentary rows", failure); }
    }
    private void dispatch(UUID deliveryId) {
        if (!inFlight.add(deliveryId)) return;
        try { executor.execute(() -> { try { processor.process(deliveryId); }
            catch (RuntimeException failure) { log.warn("Commentary processing failed for delivery {}", deliveryId, failure); }
            finally { inFlight.remove(deliveryId); } }); }
        catch (RuntimeException rejected) {
            inFlight.remove(deliveryId);
            // Keep the durable PENDING row for the bounded recovery scan. Never perform DB/model work
            // inline in the after-commit callback when the worker queue is saturated.
            log.warn("Commentary queue is full for delivery {}; leaving it pending for recovery", deliveryId);
        }
    }
    @PreDestroy public void stop() { executor.shutdown(); try { if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow(); }
        catch (InterruptedException interrupted) { executor.shutdownNow(); Thread.currentThread().interrupt(); } }
}
