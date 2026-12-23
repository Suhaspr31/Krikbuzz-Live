package com.krikbuzz.live.chat;

import com.krikbuzz.live.domain.AppUser;
import com.krikbuzz.live.domain.CricketMatch;
import com.krikbuzz.live.domain.MatchCycle;
import com.krikbuzz.live.match.MatchScoringService;
import com.krikbuzz.live.persistence.AppUserRepository;
import com.krikbuzz.live.persistence.CricketMatchRepository;
import com.krikbuzz.live.persistence.MatchCycleRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;

@Service
public class ChatService {
    private static final int MAX_PAGE_SIZE = 100;
    private final CricketMatchRepository matches;
    private final MatchCycleRepository cycles;
    private final AppUserRepository users;
    private final ChatHistoryStore history;
    private final ChatRateLimiter limiter;
    private final ChatModerationService moderation;
    private final ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;

    public ChatService(CricketMatchRepository matches, MatchCycleRepository cycles, AppUserRepository users,
                       ChatHistoryStore history, ChatRateLimiter limiter,
                       ChatModerationService moderation, ApplicationEventPublisher events, JdbcTemplate jdbc) {
        this.matches = matches; this.cycles = cycles; this.users = users;
        this.history = history; this.limiter = limiter; this.moderation = moderation; this.events = events; this.jdbc = jdbc;
    }

    @Transactional
    public ChatMessageDto send(String matchId, UUID senderId, ChatRequest request) {
        CricketMatch match = matches.findById(matchId).orElseThrow(() -> new MatchScoringService.MatchNotFoundException(matchId));
        MatchCycle cycle = cycles.findTopByMatchIdOrderByCycleNumberDesc(matchId)
                .orElseThrow(() -> new ChatExceptions.InvalidMessage("Match has no active cycle for chat"));
        String text = moderation.normalizeAndValidate(request == null ? null : request.text());
        limiter.acquire(senderId);
        moderation.requireAccepted(matchId, senderId, text);
        AppUser user = users.findById(senderId).orElseThrow(() -> new ChatExceptions.InvalidMessage("Authenticated user no longer exists"));

        long chatSeq = history.allocateNext(matchId);
        java.time.Instant createdAt = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        UUID messageId = history.insertAccepted(matchId, cycle.getId(), user.getId(), chatSeq, text, createdAt);
        ChatMessageDto response = jdbc.queryForObject("select m.id,m.match_id,m.chat_seq,u.display_name,m.text,m.created_at " +
                        "from chat_message m join app_user u on u.id=m.user_id where m.id=?",
                (rs, row) -> new ChatMessageDto("chat", rs.getObject("id", UUID.class), rs.getString("match_id"),
                        rs.getLong("chat_seq"), rs.getString("display_name"), rs.getString("text"), rs.getTimestamp("created_at").toInstant()),
                messageId);
        events.publishEvent(new ChatCommittedEvent(matchId, chatSeq));
        return response;
    }

    @Transactional(readOnly = true)
    public ChatHistoryPage history(String matchId, Long before, int limit) {
        if (!matches.existsById(matchId)) throw new MatchScoringService.MatchNotFoundException(matchId);
        if (before != null && before < 1) throw new ChatExceptions.InvalidMessage("before cursor must be positive");
        if (limit < 1 || limit > MAX_PAGE_SIZE) throw new ChatExceptions.InvalidMessage("limit must be between 1 and 100");
        if (before != null && before > history.latestSequence(matchId) + 1) throw new ChatExceptions.InvalidMessage("before cursor is ahead of chat history");
        List<ChatMessageDto> rows = history.history(matchId, before, limit + 1);
        boolean hasMore = rows.size() > limit;
        if (hasMore) rows = rows.subList(0, limit);
        Long next = hasMore ? rows.getLast().chatSeq() : null;
        return new ChatHistoryPage(matchId, limit, rows, next);
    }

    @Transactional(readOnly = true)
    public long latestSequence(String matchId) {
        if (!matches.existsById(matchId)) throw new MatchScoringService.MatchNotFoundException(matchId);
        return history.latestSequence(matchId);
    }
}
