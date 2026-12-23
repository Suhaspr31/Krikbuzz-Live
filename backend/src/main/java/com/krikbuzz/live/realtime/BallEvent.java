package com.krikbuzz.live.realtime;

import com.krikbuzz.live.match.MatchScoringService;
import java.time.Instant;

/** Public, read-only ball event shared by REST replay and WebSocket delivery. */
public record BallEvent(String type, String matchId, long seq, int cycle, int innings, int over, int ball,
        short batterRuns, short wideRuns, short noBallRuns, short byeRuns, short legByeRuns, short totalRuns,
        boolean legal, boolean wicket, String dismissal, int inningsRuns, short wickets, int legalBalls, Instant createdAt) {
    public static BallEvent from(MatchScoringService.BallView ball) {
        return new BallEvent("ball", ball.matchId(), ball.seq(), ball.cycle(), ball.innings(), ball.over(), ball.ball(),
                ball.batterRuns(), ball.wideRuns(), ball.noBallRuns(), ball.byeRuns(), ball.legByeRuns(), ball.totalRuns(),
                ball.legal(), ball.wicket(), ball.dismissal(), ball.inningsRuns(), ball.wickets(), ball.legalBalls(), ball.createdAt());
    }
}
