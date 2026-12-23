package com.krikbuzz.live.realtime;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

@Component
@ConditionalOnProperty(prefix="app.realtime.dispatcher",name="enabled",havingValue="true",matchIfMissing=true)
public class OutboxDispatcher {
    private final OutboxDispatchService dispatch;
    private final AtomicLong processedRows=new AtomicLong();
    private final AtomicReference<RuntimeException> lastFailure=new AtomicReference<>();
    public OutboxDispatcher(OutboxDispatchService dispatch){this.dispatch=dispatch;}
    @Scheduled(fixedDelayString="${app.realtime.poll-interval-ms:100}")
    public void poll(){
        try{processedRows.addAndGet(dispatch.dispatchBatch());}
        catch(RuntimeException failure){lastFailure.set(failure);throw failure;}
    }
    public long processedRows(){return processedRows.get();}
    public Optional<RuntimeException> lastFailure(){return Optional.ofNullable(lastFailure.get());}
}
