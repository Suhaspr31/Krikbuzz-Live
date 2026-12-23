package com.krikbuzz.live.chat;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.UUID;
import java.time.Instant;

@Repository
public class ChatHistoryStore {
    private final JdbcTemplate jdbc;
    public ChatHistoryStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public long allocateNext(String matchId) {
        jdbc.update("insert into chat_match_cursor(match_id,last_seq,last_published_seq) values (?,0,0) on conflict (match_id) do nothing", matchId);
        return jdbc.queryForObject("update chat_match_cursor set last_seq=last_seq+1 where match_id=? returning last_seq", Long.class, matchId);
    }

    public UUID insertAccepted(String matchId, UUID cycleId, UUID userId, long chatSeq, String text, Instant createdAt) {
        return jdbc.queryForObject("insert into chat_message(match_id,cycle_id,user_id,chat_seq,text,moderation_status,moderation_provider,created_at) " +
                        "values (?,?,?,?,?,'APPROVED','deterministic-v1',?) returning id",
                UUID.class, matchId, cycleId, userId, chatSeq, text, java.sql.Timestamp.from(createdAt));
    }

    public long latestSequence(String matchId) {
        Long latest = jdbc.queryForObject("select coalesce(max(chat_seq),0) from chat_message where match_id=? and moderation_status='APPROVED'", Long.class, matchId);
        return latest == null ? 0 : latest;
    }

    public long countBetween(String matchId, long after, long through) {
        return jdbc.queryForObject("select count(*) from chat_message where match_id=? and moderation_status='APPROVED' and chat_seq>? and chat_seq<=?",
                Long.class, matchId, after, through);
    }

    public List<ChatMessageDto> history(String matchId, Long before, int limit) {
        String sql = "select m.id,m.match_id,m.chat_seq,u.display_name,m.text,m.created_at from chat_message m " +
                "join app_user u on u.id=m.user_id where m.match_id=? and m.moderation_status='APPROVED' " +
                (before == null ? "" : "and m.chat_seq<? ") + "order by m.chat_seq desc limit ?";
        return before == null
                ? jdbc.query(sql, ChatHistoryStore::map, matchId, limit)
                : jdbc.query(sql, ChatHistoryStore::map, matchId, before, limit);
    }

    public List<ChatMessageDto> afterThrough(String matchId, long after, long through, int limit) {
        return jdbc.query("select m.id,m.match_id,m.chat_seq,u.display_name,m.text,m.created_at from chat_message m " +
                        "join app_user u on u.id=m.user_id where m.match_id=? and m.moderation_status='APPROVED' " +
                        "and m.chat_seq>? and m.chat_seq<=? order by m.chat_seq asc limit ?",
                ChatHistoryStore::map, matchId, after, through, limit);
    }

    private static ChatMessageDto map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new ChatMessageDto("chat", rs.getObject("id", UUID.class), rs.getString("match_id"),
                rs.getLong("chat_seq"), rs.getString("display_name"), rs.getString("text"), rs.getTimestamp("created_at").toInstant());
    }
}
