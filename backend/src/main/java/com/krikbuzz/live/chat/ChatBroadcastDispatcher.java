package com.krikbuzz.live.chat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Advances the durable chat publication cursor only after ordered local fan-out has been queued. */
@Service
public class ChatBroadcastDispatcher {
    private static final Logger log = LoggerFactory.getLogger(ChatBroadcastDispatcher.class);
    private static final int BATCH_SIZE = 128;
    private final JdbcTemplate jdbc;
    private final ChatHistoryStore history;
    private final ChatSessionRegistry sessions;

    public ChatBroadcastDispatcher(JdbcTemplate jdbc, ChatHistoryStore history, ChatSessionRegistry sessions) {
        this.jdbc = jdbc; this.history = history; this.sessions = sessions;
    }

    @Transactional
    public void publishCommitted(ChatCommittedEvent committed) {
        Long published = jdbc.queryForObject("select last_published_seq from chat_match_cursor where match_id=? for update",
                Long.class, committed.matchId());
        if (published == null || committed.chatSeq() <= published) return;
        long cursor = published;
        while (cursor < committed.chatSeq()) {
            var batch = history.afterThrough(committed.matchId(), cursor, committed.chatSeq(), BATCH_SIZE);
            if (batch.isEmpty()) {
                log.error("Chat publication cursor gap for match {} after seq {} through {}", committed.matchId(), cursor, committed.chatSeq());
                throw new IllegalStateException("Committed chat sequence gap");
            }
            for (ChatMessageDto message : batch) {
                if (message.chatSeq() != cursor + 1) throw new IllegalStateException("Committed chat sequence is not contiguous");
                sessions.publish(message);
                cursor = message.chatSeq();
            }
        }
        jdbc.update("update chat_match_cursor set last_published_seq=? where match_id=?", cursor, committed.matchId());
    }
}
