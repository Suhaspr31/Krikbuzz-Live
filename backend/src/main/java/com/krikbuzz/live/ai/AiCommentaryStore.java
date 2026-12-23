package com.krikbuzz.live.ai;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;

@Repository
public class AiCommentaryStore {
    private final JdbcTemplate jdbc;
    public AiCommentaryStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean ensurePending(UUID deliveryId) {
        return jdbc.update("insert into ai_commentary(delivery_id,status,created_at,updated_at) values (?,'PENDING',now(),now()) on conflict (delivery_id) do nothing", deliveryId) == 1;
    }
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean ready(UUID deliveryId, String text, String source, String model, String errorCode) {
        return jdbc.update("update ai_commentary set status='READY',commentary=?,provider=?,model=?,error_code=?,updated_at=now() where delivery_id=? and status='PENDING'",
                text, source, model, errorCode, deliveryId) == 1;
    }
    public List<UUID> pending(int limit) {
        return jdbc.query("select delivery_id from ai_commentary where status='PENDING' order by created_at,delivery_id limit ?",
                (rs, row) -> rs.getObject(1, UUID.class), limit);
    }
    public CommentaryPage page(String matchId, Long before, int limit) {
        if (before != null && before < 1) throw new AiExceptions.InvalidQuestion("Commentary cursor must be positive");
        if (limit < 1 || limit > 100) throw new AiExceptions.InvalidQuestion("Commentary limit must be between 1 and 100");
        String sql = "select a.delivery_id,d.seq,c.cycle_number,i.innings_number,d.over_number,d.delivery_in_over,a.status,a.commentary,a.provider,d.created_at " +
                "from ai_commentary a join delivery_record d on d.id=a.delivery_id join match_cycle c on c.id=d.cycle_id join innings_state i on i.id=d.innings_id " +
                "where d.match_id=? " + (before == null ? "" : "and d.seq<? ") + "order by d.seq desc limit ?";
        List<CommentaryResponse> rows = before == null
                ? jdbc.query(sql, AiCommentaryStore::map, matchId, limit + 1)
                : jdbc.query(sql, AiCommentaryStore::map, matchId, before, limit + 1);
        boolean more = rows.size() > limit;
        if (more) rows = rows.subList(0, limit);
        Long next = more ? rows.getLast().seq() : null;
        return new CommentaryPage(matchId, limit, rows, next);
    }
    private static CommentaryResponse map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new CommentaryResponse(rs.getObject("delivery_id", UUID.class), rs.getLong("seq"), rs.getInt("cycle_number"),
                rs.getInt("innings_number"), rs.getInt("over_number"), rs.getInt("delivery_in_over"), rs.getString("status"),
                rs.getString("commentary"), rs.getString("provider"), rs.getTimestamp("created_at").toInstant());
    }
}
