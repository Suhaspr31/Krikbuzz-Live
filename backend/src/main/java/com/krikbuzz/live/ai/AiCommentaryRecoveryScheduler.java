package com.krikbuzz.live.ai;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "app.ai", name = "recovery-scheduling-enabled", havingValue = "true", matchIfMissing = true)
public class AiCommentaryRecoveryScheduler {
    private final AiCommentaryCoordinator coordinator;

    public AiCommentaryRecoveryScheduler(AiCommentaryCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    @Scheduled(fixedDelayString = "${app.ai.recovery-interval-ms:30000}", initialDelayString = "${app.ai.recovery-initial-delay-ms:10000}")
    public void recoverPending() {
        coordinator.recoverPending();
    }
}
