package com.krikbuzz.live.match;

import com.krikbuzz.live.domain.*;
import com.krikbuzz.live.persistence.*;
import com.krikbuzz.live.scoring.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class MatchScoringService {
    private final CricketMatchRepository matches;
    private final MatchCycleRepository cycles;
    private final InningsStateRepository innings;
    private final MatchCyclePlayerRepository players;
    private final DeliveryRecordRepository deliveries;
    private final TeamRepository teams;
    private final PlayerRepository playerRepository;
    private final DemoMatchBootstrap bootstrap;
    private final DeliveryPersistenceService persistence;
    private final CricketScoringEngine engine;
    private final JdbcTemplate jdbc;

    public MatchScoringService(CricketMatchRepository matches, MatchCycleRepository cycles, InningsStateRepository innings,
            MatchCyclePlayerRepository players, DeliveryRecordRepository deliveries, TeamRepository teams,
            PlayerRepository playerRepository, DemoMatchBootstrap bootstrap, DeliveryPersistenceService persistence,
            CricketScoringEngine engine, JdbcTemplate jdbc) {
        this.matches=matches; this.cycles=cycles; this.innings=innings; this.players=players; this.deliveries=deliveries;
        this.teams=teams; this.playerRepository=playerRepository; this.bootstrap=bootstrap; this.persistence=persistence;
        this.engine=engine; this.jdbc=jdbc;
    }

    @Transactional
    public Optional<BallView> simulate(String matchId, boolean automatic) {
        if (automatic && !acquireLease(matchId)) return Optional.empty();
        CricketMatch match = matches.findByIdForUpdate(matchId).orElseThrow(() -> new MatchNotFoundException(matchId));
        MatchCycle cycle = cycles.findTopByMatchIdOrderByCycleNumberDesc(matchId).orElseGet(() -> createCycle(match, 1));
        if (cycle.getStatus() == CycleStatus.COMPLETE) cycle = createCycle(match, cycle.getCycleNumber()+1);
        InningsState state = innings.findTopByCycleIdOrderByInningsNumberDesc(cycle.getId()).orElseThrow();
        if (state.getStatus() == InningsStatus.COMPLETE) {
            if (state.getInningsNumber() == 1) {
                state = new InningsState(cycle, (short)2, cycle.getMatch().getAwayTeam(), cycle.getMatch().getHomeTeam());
                innings.save(state);
            } else {
                cycle.complete(); match.setStatus(MatchStatus.COMPLETE);
                cycle = createCycle(match, cycle.getCycleNumber()+1);
                state = innings.findTopByCycleIdOrderByInningsNumberDesc(cycle.getId()).orElseThrow();
            }
        }
        cycle.start(); match.setStatus(MatchStatus.LIVE);
        List<MatchCyclePlayer> batting = players.findByCycleIdAndTeamIdOrderByShirtNumber(cycle.getId(), state.getBattingTeam().getId());
        List<MatchCyclePlayer> bowling = players.findByCycleIdAndTeamIdOrderByShirtNumber(cycle.getId(), state.getBowlingTeam().getId());
        if (batting.size() < 11 || bowling.size() < 11) throw new IllegalStateException("Demo roster must contain 11 players per team");
        long nextSeq = match.getLastSeq()+1;
        DeliveryOutcome outcome = generated(nextSeq);
        ScoreState before = new ScoreState(state.getRuns(),state.getWickets(),state.getLegalBalls(),state.getStrikerSlot(),state.getNonStrikerSlot(),state.getNextBatterSlot());
        int target = state.getInningsNumber()==2 ? innings.findByCycleIdAndInningsNumber(cycle.getId(),(short)1).orElseThrow().getRuns()+1 : 0;
        ScoringResult result = engine.apply(before,outcome,state.getInningsNumber()==2,target);
        InningsState active = state; MatchCycle activeCycle = cycle; CricketMatch activeMatch = match;
        int over = before.legalBalls()/6;
        short physicalBall = (short)(deliveries.countByInningsIdAndOverNumber(state.getId(),over)+1);
        Player striker = batting.get(before.strikerSlot()).getPlayer();
        Player nonStriker = batting.get(before.nonStrikerSlot()).getPlayer();
        Player bowler = bowling.get((over+1)%11).getPlayer();
        Player dismissed = outcome.wicket() ? batting.get(outcome.dismissedPosition()==BatterPosition.STRIKER ? before.strikerSlot() : before.nonStrikerSlot()).getPlayer() : null;
        long seq = persistence.persist(matchId,"delivery", n -> new DeliveryRecord(activeMatch,activeCycle,active,n,over,physicalBall,
                striker,nonStriker,bowler,outcome.batterRuns(),outcome.wideRuns(),outcome.noBallRuns(),outcome.byeRuns(),outcome.legByeRuns(),outcome.penaltyRuns(),
                outcome.totalRuns(),outcome.legal(),outcome.wicket(),outcome.dismissal()==null?null:outcome.dismissal().name(),dismissed),
                d -> Map.of("type","delivery","seq",d.sequence(),"matchId",matchId,"cycle",activeCycle.getCycleNumber(),"innings",active.getInningsNumber(),"totalRuns",d.getTotalRuns()),
                d -> { active.applyScore(result.state().runs(),result.state().wickets(),result.state().legalBalls(),result.state().strikerSlot(),result.state().nonStrikerSlot(),result.state().nextBatterSlot());
                    if (result.inningsComplete()) active.complete(); });
        if (result.inningsComplete() && active.getInningsNumber()==2) { activeCycle.complete(); activeMatch.setStatus(MatchStatus.COMPLETE); }
        return Optional.of(new BallView(seq,matchId,activeCycle.getCycleNumber(),active.getInningsNumber(),over,physicalBall,
                outcome.batterRuns(),outcome.wideRuns(),outcome.noBallRuns(),outcome.byeRuns(),outcome.legByeRuns(),outcome.totalRuns(),outcome.legal(),outcome.wicket(),
                outcome.dismissal()==null?null:outcome.dismissal().name(),result.state().runs(),result.state().wickets(),result.state().legalBalls()));
    }

    private boolean acquireLease(String matchId) {
        return jdbc.update("insert into simulator_lease(match_id,owner_id,lease_until,generation) values (?, ?, now()+interval '8 seconds',1) " +
                "on conflict(match_id) do update set owner_id=excluded.owner_id, lease_until=excluded.lease_until, " +
                "generation=case when simulator_lease.owner_id=excluded.owner_id then simulator_lease.generation else simulator_lease.generation+1 end, updated_at=now() " +
                "where simulator_lease.owner_id=excluded.owner_id or simulator_lease.lease_until<=now()", matchId, INSTANCE_ID)>0;
    }
    private static final String INSTANCE_ID = UUID.randomUUID().toString();
    private MatchCycle createCycle(CricketMatch match, int number) {
        MatchCycle cycle = cycles.saveAndFlush(new MatchCycle(match,number)); cycle.start();
        if (number > 1) bootstrap.addRoster(cycle.getId(),match.getHomeTeam().getId(),"Striker");
        if (number > 1) bootstrap.addRoster(cycle.getId(),match.getAwayTeam().getId(),"Challenger");
        innings.save(new InningsState(cycle,(short)1,match.getHomeTeam(),match.getAwayTeam()));
        return cycle;
    }
    private DeliveryOutcome generated(long seq) {
        int n = Math.floorMod((int)(seq*37+11),20);
        if (n==0) return DeliveryOutcome.wide((short)1);
        if (n==1) return DeliveryOutcome.noBall((short)1,(short)1);
        if (n==2) return new DeliveryOutcome((short)0,(short)0,(short)0,(short)1,(short)0,(short)0,null,null);
        if (n==3) return new DeliveryOutcome((short)0,(short)0,(short)0,(short)0,(short)1,(short)0,null,null);
        if (n==4) return DeliveryOutcome.wicket(DismissalType.BOWLED,BatterPosition.STRIKER);
        return DeliveryOutcome.bat((short)(n%7));
    }

    public record BallView(long seq,String matchId,int cycle,int innings,int over,int ball,short batterRuns,short wideRuns,short noBallRuns,
            short byeRuns,short legByeRuns,short totalRuns,boolean legal,boolean wicket,String dismissal,int inningsRuns,short wickets,int legalBalls) { }
    public static class MatchNotFoundException extends RuntimeException { public MatchNotFoundException(String id){super("Match not found: "+id);} }
}
