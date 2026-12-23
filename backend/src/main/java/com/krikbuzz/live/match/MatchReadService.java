package com.krikbuzz.live.match;

import com.krikbuzz.live.domain.*;
import com.krikbuzz.live.persistence.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.time.Instant;

@Service
public class MatchReadService {
    private final CricketMatchRepository matches;
    private final MatchCycleRepository cycles;
    private final InningsStateRepository innings;
    private final MatchCyclePlayerRepository players;
    private final DeliveryRecordRepository deliveries;
    private final JdbcTemplate jdbc;
    public MatchReadService(CricketMatchRepository matches, MatchCycleRepository cycles, InningsStateRepository innings,
                            MatchCyclePlayerRepository players, DeliveryRecordRepository deliveries, JdbcTemplate jdbc) {
        this.matches=matches;this.cycles=cycles;this.innings=innings;this.players=players;this.deliveries=deliveries;this.jdbc=jdbc;
    }
    @Transactional(readOnly=true)
    public List<MatchSummary> list() { return matches.findAll().stream().map(m -> summary(m)).toList(); }
    @Transactional(readOnly=true)
    public MatchSummary get(String id) { return summary(matches.findById(id).orElseThrow(() -> new MatchScoringService.MatchNotFoundException(id))); }
    private MatchSummary summary(CricketMatch m) {
        MatchCycle cycle=cycles.findTopByMatchIdOrderByCycleNumberDesc(m.getId()).orElse(null);
        InningsState i=cycle==null?null:innings.findTopByCycleIdOrderByInningsNumberDesc(cycle.getId()).orElse(null);
        String striker=null, nonStriker=null;
        if(i!=null) {
            List<MatchCyclePlayer> roster=players.findByCycleIdAndTeamIdOrderByShirtNumber(cycle.getId(),i.getBattingTeam().getId());
            if(roster.size()>i.getStrikerSlot()) striker=roster.get(i.getStrikerSlot()).getPlayer().getDisplayName();
            if(roster.size()>i.getNonStrikerSlot()) nonStriker=roster.get(i.getNonStrikerSlot()).getPlayer().getDisplayName();
        }
        BigDecimal rate=i==null||i.getLegalBalls()==0?BigDecimal.ZERO:BigDecimal.valueOf(i.getRuns()*6.0/i.getLegalBalls()).setScale(2,RoundingMode.HALF_UP);
        return new MatchSummary(m.getId(),m.getStatus().name(),m.getHomeTeam().getName(),m.getAwayTeam().getName(),
                cycle==null?0:cycle.getCycleNumber(),i==null?0:i.getInningsNumber(),i==null?0:i.getRuns(),i==null?0:i.getWickets(),
                i==null?0:i.getLegalBalls()/6,i==null?0:i.getLegalBalls()%6,rate,striker,nonStriker,m.getLastSeq());
    }
    @Transactional(readOnly=true)
    public BallPage balls(String id,long since,int limit) {
        return ballsThrough(id, since, Long.MAX_VALUE, limit);
    }
    @Transactional(readOnly=true)
    public BallPage ballsThrough(String id,long since,long through,int limit) {
        if(!matches.existsById(id)) throw new MatchScoringService.MatchNotFoundException(id);
        var rows=jdbc.query("select * from (select d.seq,c.cycle_number,i.innings_number,d.over_number,d.delivery_in_over,d.batter_runs,d.wide_runs,d.no_ball_runs,d.bye_runs,d.leg_bye_runs,d.total_runs,d.legal_delivery,d.wicket,d.dismissal_type,d.created_at, " +
                "sum(d.total_runs) over(partition by d.innings_id order by d.seq) score_runs, sum(case when d.wicket then 1 else 0 end) over(partition by d.innings_id order by d.seq) score_wickets, sum(case when d.legal_delivery then 1 else 0 end) over(partition by d.innings_id order by d.seq) score_legal " +
                "from delivery_record d join match_cycle c on c.id=d.cycle_id join innings_state i on i.id=d.innings_id where d.match_id=?) history where seq>? and seq<=? order by seq limit ?",
                (rs,n)->new MatchScoringService.BallView(rs.getLong("seq"),id,rs.getInt("cycle_number"),rs.getShort("innings_number"),rs.getInt("over_number"),rs.getShort("delivery_in_over"),rs.getShort("batter_runs"),rs.getShort("wide_runs"),rs.getShort("no_ball_runs"),rs.getShort("bye_runs"),rs.getShort("leg_bye_runs"),rs.getShort("total_runs"),rs.getBoolean("legal_delivery"),rs.getBoolean("wicket"),rs.getString("dismissal_type"),rs.getInt("score_runs"),rs.getShort("score_wickets"),rs.getInt("score_legal"),rs.getTimestamp("created_at").toInstant()),id,since,through,limit+1);
        boolean more=rows.size()>limit; if(more) rows=rows.subList(0,limit);
        return new BallPage(rows,rows.isEmpty()?since:rows.get(rows.size()-1).seq(),more);
    }
    @Transactional(readOnly=true)
    public long latestSequence(String id) {
        if(!matches.existsById(id)) throw new MatchScoringService.MatchNotFoundException(id);
        return jdbc.queryForObject("select coalesce(max(seq),0) from delivery_record where match_id=?",Long.class,id);
    }
    @Transactional(readOnly=true)
    public MatchScoringService.BallView ball(String id,long seq) {
        var page=ballsThrough(id,seq-1,seq,1);
        return page.balls().stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Committed delivery not found: "+id+"/"+seq));
    }
    public record MatchSummary(String id,String status,String homeTeam,String awayTeam,int cycle,int innings,int runs,short wickets,int overs,int balls,BigDecimal runRate,String striker,String nonStriker,long latestSeq) { }
    public record BallPage(List<MatchScoringService.BallView> balls,long nextSince,boolean hasMore) { }
}
