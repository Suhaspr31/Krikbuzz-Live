package com.krikbuzz.live.prediction;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.krikbuzz.live.persistence.CricketMatchRepository;
import com.krikbuzz.live.match.MatchScoringService;

import java.time.Instant;
import java.util.List;

/** Derives the upcoming-over window from committed innings and delivery timestamps. */
@Service
public class PredictionWindowService {
    private final JdbcTemplate jdbc;
    private final CricketMatchRepository matches;

    public PredictionWindowService(JdbcTemplate jdbc, CricketMatchRepository matches) {
        this.jdbc = jdbc;
        this.matches = matches;
    }

    @Transactional(readOnly = true)
    public PredictionWindow current(String matchId) {
        if (!matches.existsById(matchId)) throw new MatchScoringService.MatchNotFoundException(matchId);
        List<Row> rows = jdbc.query("select c.cycle_number,i.innings_number,i.legal_balls,i.status,i.created_at, " +
                        "(select max(d.created_at) from delivery_record d where d.innings_id=i.id) last_delivery_at, " +
                        "exists(select 1 from delivery_record d where d.innings_id=i.id and d.over_number=(i.legal_balls/6)) over_started, " +
                        "(select min(d.created_at) from delivery_record d where d.innings_id=i.id and d.over_number=(i.legal_balls/6)) current_over_started_at " +
                        "from match_cycle c join innings_state i on i.cycle_id=c.id " +
                        "where c.match_id=? order by c.cycle_number desc,i.innings_number desc limit 1",
                (rs, row) -> new Row(rs.getInt("cycle_number"), rs.getInt("innings_number"), rs.getInt("legal_balls"),
                        rs.getString("status"), rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("last_delivery_at") == null ? null : rs.getTimestamp("last_delivery_at").toInstant(),
                        rs.getBoolean("over_started"), rs.getTimestamp("current_over_started_at") == null ? null
                        : rs.getTimestamp("current_over_started_at").toInstant()), matchId);
        if (rows.isEmpty()) return new PredictionWindow(matchId, 0, 0, 0, null, null, false, 0, "NO_ACTIVE_INNINGS");
        Row row = rows.getFirst();
        if (!row.inningsStatus().equals("READY") && !row.inningsStatus().equals("LIVE")) {
            return new PredictionWindow(matchId, row.cycle(), row.innings(), row.legalBalls() / 6,
                    row.inningsCreatedAt(), null, false, 0, "NO_ACTIVE_INNINGS");
        }
        int targetOver = upcomingOver(row.legalBalls(), row.overStarted());
        Instant opensAt = row.overStarted() ? row.currentOverStartedAt()
                : row.lastDeliveryAt() == null ? row.inningsCreatedAt() : row.lastDeliveryAt();
        // The window stays open until the first committed delivery for targetOver.
        // This gives fans the whole preceding over to submit without pausing simulation.
        return new PredictionWindow(matchId, row.cycle(), row.innings(), targetOver, opensAt,
                null, true, 0, "OPEN");
    }

    static int upcomingOver(int legalBalls, boolean currentOverStarted) {
        if (legalBalls < 0) throw new IllegalArgumentException("legalBalls must be nonnegative");
        return legalBalls / 6 + (currentOverStarted ? 1 : 0);
    }

    private record Row(int cycle, int innings, int legalBalls, String inningsStatus,
                       Instant inningsCreatedAt, Instant lastDeliveryAt, boolean overStarted,
                       Instant currentOverStartedAt) { }
}
