package com.krikbuzz.live.ai;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

public record MatchSnapshot(String matchId, String status, String homeTeam, String awayTeam,
                            int cycle, int innings, String battingTeam, String striker, String nonStriker, int runs, int wickets,
                            int legalBalls, BigDecimal runRate, Integer target, long sequence,
                            Instant capturedAt, List<DeliveryFact> recentDeliveries) {
    public MatchSnapshot { recentDeliveries = List.copyOf(recentDeliveries); }
    /** Keeps existing test and fixture construction source-compatible when batter slots are absent. */
    public MatchSnapshot(String matchId, String status, String homeTeam, String awayTeam,
                         int cycle, int innings, String battingTeam, int runs, int wickets,
                         int legalBalls, BigDecimal runRate, Integer target, long sequence,
                         Instant capturedAt, List<DeliveryFact> recentDeliveries) {
        this(matchId, status, homeTeam, awayTeam, cycle, innings, battingTeam, null, null, runs, wickets,
                legalBalls, runRate, target, sequence, capturedAt, recentDeliveries);
    }
    public int overs() { return legalBalls / 6; }
    public int balls() { return legalBalls % 6; }
    public List<DeliveryFact> latestOver() {
        if (recentDeliveries.isEmpty()) return List.of();
        DeliveryFact latest = recentDeliveries.getLast();
        return recentDeliveries.stream().filter(ball -> ball.innings() == latest.innings()
                && ball.cycle() == latest.cycle() && ball.over() == latest.over()).toList();
    }
    public Set<String> groundedNumbers() {
        var numbers = new java.util.HashSet<String>();
        for (long value : new long[]{cycle, innings, runs, wickets, legalBalls, overs(), balls(), sequence}) numbers.add(Long.toString(value));
        if (target != null) numbers.add(Integer.toString(target));
        if (runRate != null) { numbers.add(runRate.stripTrailingZeros().toPlainString()); numbers.add(runRate.toPlainString()); }
        for (DeliveryFact ball : recentDeliveries) for (long value : new long[]{ball.seq(), ball.totalRuns(), ball.batterRuns(), ball.over(), ball.ball()}) numbers.add(Long.toString(value));
        return Set.copyOf(numbers);
    }
    public String factsText() {
        StringBuilder out = new StringBuilder(1200);
        out.append("matchId=").append(matchId).append("; status=").append(status).append("; home=").append(homeTeam)
                .append("; away=").append(awayTeam).append("; cycle=").append(cycle).append("; innings=").append(innings)
                .append("; battingTeam=").append(battingTeam).append("; striker=").append(striker).append("; nonStriker=").append(nonStriker)
                .append("; runs=").append(runs).append("; wickets=").append(wickets)
                .append("; overs=").append(overs()).append('.').append(balls()).append("; legalBalls=").append(legalBalls)
                .append("; runRate=").append(runRate).append("; target=").append(target).append("; latestDeliverySeq=").append(sequence)
                .append("; capturedAt=").append(capturedAt).append("; recentDeliveries=");
        recentDeliveries.forEach(ball -> out.append("[cycle=").append(ball.cycle()).append(",innings=").append(ball.innings())
                .append(",over=").append(ball.over()).append(",ball=").append(ball.ball()).append(",runs=").append(ball.totalRuns())
                .append(",batterRuns=").append(ball.batterRuns()).append(",wicket=").append(ball.wicket())
                .append(",dismissal=").append(ball.dismissal()).append(",seq=").append(ball.seq()).append(']'));
        return out.toString();
    }
}
