package com.krikbuzz.live.prediction;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.krikbuzz.live.persistence.CricketMatchRepository;
import com.krikbuzz.live.match.MatchScoringService;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Derives the upcoming-over window from committed innings and delivery timestamps. */
@Service
public class PredictionWindowService {
    private final JdbcTemplate jdbc;
    private final CricketMatchRepository matches;
    private final Duration windowDuration;

    public PredictionWindowService(JdbcTemplate jdbc, CricketMatchRepository matches,
                                   @Value("${app.prediction.window-seconds:18}") long windowSeconds) {
        validateWindowSeconds(windowSeconds);
        this.jdbc = jdbc;
        this.matches = matches;
        this.windowDuration = Duration.ofSeconds(windowSeconds);
    }

    @Transactional(readOnly = true)
    public PredictionWindow current(String matchId) {
        if (!matches.existsById(matchId)) throw new MatchScoringService.MatchNotFoundException(matchId);
        List<Row> rows = jdbc.query("select c.cycle_number,i.innings_number,i.legal_balls,i.status,i.created_at, " +
                        "(select max(d.created_at) from delivery_record d where d.innings_id=i.id) last_delivery_at, " +
                        "exists(select 1 from delivery_record d where d.innings_id=i.id and d.over_number=(i.legal_balls/6)) over_started " +
                        "from match_cycle c join innings_state i on i.cycle_id=c.id " +
                        "where c.match_id=? order by c.cycle_number desc,i.innings_number desc limit 1",
                (rs, row) -> new Row(rs.getInt("cycle_number"), rs.getInt("innings_number"), rs.getInt("legal_balls"),
                        rs.getString("status"), rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("last_delivery_at") == null ? null : rs.getTimestamp("last_delivery_at").toInstant(),
                        rs.getBoolean("over_started")), matchId);
        if (rows.isEmpty()) return new PredictionWindow(matchId, 0, 0, 0, null, null, false, 0, "NO_ACTIVE_INNINGS");
        Row row = rows.getFirst();
        int targetOver = row.legalBalls() / 6;
        Instant opensAt = row.lastDeliveryAt() == null ? row.inningsCreatedAt() : row.lastDeliveryAt();
        Instant closesAt = opensAt.plus(windowDuration);
        Instant now = Instant.now();
        boolean windowEligible = row.legalBalls() % 6 == 0 && !row.overStarted()
                && (row.inningsStatus().equals("READY") || row.inningsStatus().equals("LIVE"));
        boolean open = windowEligible && isOpenAt(now, closesAt);
        String status = !windowEligible ? (row.legalBalls() % 6 == 0 ? "OVER_ALREADY_STARTED" : "OVER_IN_PROGRESS")
                : open ? "OPEN" : "WINDOW_EXPIRED";
        long remaining = open ? Math.max(1, Duration.between(now, closesAt).toSeconds()) : 0;
        return new PredictionWindow(matchId, row.cycle(), row.innings(), targetOver, opensAt, closesAt, open, remaining, status);
    }

    static boolean isOpenAt(Instant now, Instant closesAt) {
        return now.isBefore(closesAt);
    }

    static void validateWindowSeconds(long windowSeconds) {
        if (windowSeconds < 12 || windowSeconds > 20) {
            throw new IllegalArgumentException("app.prediction.window-seconds must be between 12 and 20");
        }
    }

    private record Row(int cycle, int innings, int legalBalls, String inningsStatus,
                       Instant inningsCreatedAt, Instant lastDeliveryAt, boolean overStarted) { }
}
