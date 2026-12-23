package com.krikbuzz.live.chat;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class ChatCommitListener {
    private final ChatBroadcastDispatcher dispatcher;
    public ChatCommitListener(ChatBroadcastDispatcher dispatcher) { this.dispatcher = dispatcher; }
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterCommit(ChatCommittedEvent event) { dispatcher.publishCommitted(event); }
}
