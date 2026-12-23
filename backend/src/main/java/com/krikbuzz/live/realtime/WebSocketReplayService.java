package com.krikbuzz.live.realtime;

import com.krikbuzz.live.match.MatchReadService;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Qualifier;
import java.util.concurrent.Executor;

@Service
public class WebSocketReplayService {
    private static final int PAGE_SIZE = 128;
    private final MatchReadService reads;
    private final Executor replayExecutor;
    public WebSocketReplayService(MatchReadService reads, @Qualifier("realtimeReplayExecutor") Executor realtimeReplayExecutor) {
        this.reads = reads; this.replayExecutor = realtimeReplayExecutor;
    }
    public void start(RealtimeClient client, String matchId, long since) {
        try { replayExecutor.execute(() -> replay(client, matchId, since)); }
        catch (RuntimeException rejected) { client.close(org.springframework.web.socket.CloseStatus.SERVICE_RESTARTED); }
    }
    private void replay(RealtimeClient client, String matchId, long since) {
        long boundary;
        try { boundary = reads.latestSequence(matchId); }
        catch (RuntimeException failure) { client.close(org.springframework.web.socket.CloseStatus.SERVER_ERROR); return; }
        if (since > boundary) { client.close(new org.springframework.web.socket.CloseStatus(1008, "Cursor is ahead of the match")); return; }
        long cursor = since;
        try {
            while (cursor < boundary && !client.isClosed()) {
                var page = reads.ballsThrough(matchId, cursor, boundary, PAGE_SIZE);
                if (page.balls().isEmpty()) { client.close(org.springframework.web.socket.CloseStatus.SERVICE_RESTARTED); return; }
                for (var ball : page.balls()) {
                    if (!client.offerReplay(BallEvent.from(ball))) return;
                    cursor = ball.seq();
                }
                if (!page.hasMore()) break;
            }
            client.finishReplay(boundary);
        } catch (RuntimeException failure) {
            client.close(org.springframework.web.socket.CloseStatus.SERVER_ERROR);
        }
    }
}
