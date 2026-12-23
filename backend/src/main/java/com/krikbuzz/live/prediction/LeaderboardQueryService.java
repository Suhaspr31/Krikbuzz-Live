package com.krikbuzz.live.prediction;

import com.krikbuzz.live.match.MatchScoringService;
import com.krikbuzz.live.persistence.CricketMatchRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class LeaderboardQueryService {
    private static final String RANKED = "with totals as (" +
            "select u.id user_id,u.display_name,coalesce(sum(a.points),0)::integer points," +
            "count(p.id) filter (where p.state <> 'VOID') prediction_count," +
            "count(a.id) settled_count,count(a.id) filter (where a.actual_bucket=p.bucket) correct_count," +
            "min(a.settled_at) filter (where a.points > 0) first_points_at " +
            "from prediction p join app_user u on u.id=p.user_id " +
            "left join prediction_award a on a.prediction_id=p.id " +
            "where p.match_id=? group by u.id,u.display_name), ranked as (" +
            "select row_number() over(order by points desc, first_points_at asc nulls last, user_id asc) rank," +
            "user_id,display_name,points,prediction_count,settled_count,correct_count," +
            "case when settled_count=0 then null else round(correct_count::numeric*100/settled_count,2) end accuracy_percent " +
            "from totals) ";

    private final JdbcTemplate jdbc;
    private final CricketMatchRepository matches;
    public LeaderboardQueryService(JdbcTemplate jdbc, CricketMatchRepository matches) { this.jdbc = jdbc; this.matches = matches; }

    @Transactional(readOnly = true)
    public LeaderboardResponse page(String matchId, int page, int size) {
        requireMatch(matchId);
        long total = jdbc.queryForObject("select count(distinct user_id) from prediction where match_id=? and state <> 'VOID'", Long.class, matchId);
        List<LeaderboardEntry> entries = jdbc.query(RANKED +
                        "select rank,user_id,display_name,points,prediction_count,settled_count,correct_count,accuracy_percent " +
                        "from ranked order by rank limit ? offset ?",
                (rs, row) -> entry(rs.getLong("rank"), rs.getObject("user_id", UUID.class), rs.getString("display_name"),
                        rs.getInt("points"), rs.getLong("prediction_count"), rs.getLong("settled_count"),
                        rs.getLong("correct_count"), rs.getBigDecimal("accuracy_percent")), matchId, size, (long) page * size);
        return new LeaderboardResponse(matchId, page, size, total, entries);
    }

    @Transactional(readOnly = true)
    public LeaderboardMeResponse me(String matchId, UUID userId) {
        requireMatch(matchId);
        List<LeaderboardMeResponse> rows = jdbc.query(RANKED +
                        "select rank,user_id,points,prediction_count,settled_count,correct_count,accuracy_percent from ranked where user_id=?",
                (rs, row) -> new LeaderboardMeResponse(matchId, rs.getObject("user_id", UUID.class), rs.getLong("rank"),
                        rs.getInt("points"), rs.getLong("prediction_count"), rs.getLong("settled_count"),
                        rs.getLong("correct_count"), rs.getBigDecimal("accuracy_percent")), matchId, userId);
        if (!rows.isEmpty()) return rows.getFirst();
        return new LeaderboardMeResponse(matchId, userId, null, 0, 0, 0, 0, null);
    }

    private void requireMatch(String matchId) {
        if (!matches.existsById(matchId)) throw new MatchScoringService.MatchNotFoundException(matchId);
    }

    private static LeaderboardEntry entry(long rank, UUID userId, String name, int points,
                                          long predictionCount, long settledCount, long correctCount,
                                          BigDecimal accuracy) {
        return new LeaderboardEntry(rank, userId, name, points, predictionCount, settledCount, correctCount, accuracy);
    }
}
