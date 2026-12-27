package com.krikbuzz.live.realtime;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

@Component
@ConditionalOnProperty(prefix="app.realtime.dispatcher",name="enabled",havingValue="true",matchIfMissing=true)
public class OutboxDispatcher {
    private static final Logger log=LoggerFactory.getLogger(OutboxDispatcher.class);
    private final OutboxDispatchService dispatch;
    private final AtomicLong processedRows=new AtomicLong();
    private final AtomicReference<RuntimeException> lastFailure=new AtomicReference<>();
    private volatile int consecutiveStorageFailures;
    private volatile Instant retryAfter=Instant.MIN;
    public OutboxDispatcher(OutboxDispatchService dispatch){this.dispatch=dispatch;}
    @Scheduled(fixedDelayString="${app.realtime.poll-interval-ms:100}")
    public void poll(){
        if(Instant.now().isBefore(retryAfter)) return;
        try{
            processedRows.addAndGet(dispatch.dispatchBatch());
            consecutiveStorageFailures=0;
            retryAfter=Instant.MIN;
            lastFailure.set(null);
        } catch(DataAccessException unavailable){
            if(!(unavailable instanceof DataAccessResourceFailureException)
                    && !(unavailable instanceof TransientDataAccessException)) throw unavailable;
            int attempt=Math.min(++consecutiveStorageFailures,5);
            long delaySeconds=retryDelaySeconds(attempt);
            retryAfter=Instant.now().plusSeconds(delaySeconds);
            lastFailure.set(unavailable);
            log.warn("Outbox dispatcher storage unavailable; retrying in {} seconds (attempt {})",delaySeconds,attempt);
        } catch(RuntimeException failure){lastFailure.set(failure);throw failure;}
    }
    static long retryDelaySeconds(int attempt){
        if(attempt<1) return 0;
        return Math.min(3L << (Math.min(attempt,5)-1),30L);
    }
    public long processedRows(){return processedRows.get();}
    public Optional<RuntimeException> lastFailure(){return Optional.ofNullable(lastFailure.get());}
}
