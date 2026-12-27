package com.krikbuzz.live.ai;

import com.krikbuzz.live.match.MatchReadService;
import com.krikbuzz.live.match.MatchScoringService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class MatchContextBuilder {
    private final MatchReadService reads;
    private final JdbcTemplate jdbc;
    public MatchContextBuilder(MatchReadService reads, JdbcTemplate jdbc) { this.reads = reads; this.jdbc = jdbc; }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public MatchSnapshot snapshot(String matchId) {
        var summary = reads.get(matchId);
        Current current = jdbc.query("select c.id cycle_id,i.id innings_id,c.cycle_number,i.innings_number,bt.name batting_team,i.runs,i.wickets,i.legal_balls, " +
                        "(select first_i.runs from innings_state first_i where first_i.cycle_id=c.id and first_i.innings_number=1) first_runs " +
                        "from match_cycle c join innings_state i on i.cycle_id=c.id join team bt on bt.id=i.batting_team_id " +
                        "where c.match_id=? order by c.cycle_number desc,i.innings_number desc limit 1",
                rs -> rs.next() ? new Current(rs.getObject("cycle_id", UUID.class), rs.getObject("innings_id", UUID.class), rs.getInt("cycle_number"), rs.getInt("innings_number"),
                        rs.getString("batting_team"), rs.getInt("runs"), rs.getInt("wickets"), rs.getInt("legal_balls"),
                        (Integer) rs.getObject("first_runs")) : null, matchId);
        long sequence = reads.latestSequence(matchId);
        if (current == null) return new MatchSnapshot(matchId, summary.status(), summary.homeTeam(), summary.awayTeam(), 0, 0,
                null, summary.striker(), summary.nonStriker(), 0, 0, 0, BigDecimal.ZERO, null, sequence, Instant.now(), List.of());
        List<DeliveryFact> recent = jdbc.query("select d.seq,c.cycle_number,i.innings_number,d.over_number,d.delivery_in_over,d.total_runs,d.batter_runs,d.legal_delivery,d.wicket,d.dismissal_type " +
                        "from delivery_record d join match_cycle c on c.id=d.cycle_id join innings_state i on i.id=d.innings_id " +
                        "where d.match_id=? and d.cycle_id=? and d.innings_id=? order by d.seq",
                (rs, row) -> new DeliveryFact(rs.getLong("seq"), rs.getInt("cycle_number"), rs.getInt("innings_number"),
                        rs.getInt("over_number"), rs.getInt("delivery_in_over"), rs.getInt("total_runs"), rs.getInt("batter_runs"),
                        rs.getBoolean("legal_delivery"), rs.getBoolean("wicket"), rs.getString("dismissal_type")),
                matchId, current.cycleId(), current.inningsId());
        var ordered = new ArrayList<>(recent); java.util.Collections.reverse(ordered);
        BigDecimal rate = current.legalBalls() == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(current.runs() * 6.0 / current.legalBalls()).setScale(2, java.math.RoundingMode.HALF_UP);
        Integer target = current.innings() == 2 && current.firstRuns() != null ? current.firstRuns() + 1 : null;
        return new MatchSnapshot(matchId, summary.status(), summary.homeTeam(), summary.awayTeam(), current.cycle(), current.innings(),
                current.battingTeam(), summary.striker(), summary.nonStriker(), current.runs(), current.wickets(),
                current.legalBalls(), rate, target, sequence, Instant.now(), ordered);
    }

    private record Current(UUID cycleId, UUID inningsId, int cycle, int innings, String battingTeam, int runs, int wickets,
                           int legalBalls, Integer firstRuns) { }
}
