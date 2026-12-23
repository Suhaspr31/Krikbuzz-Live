package com.krikbuzz.live.realtime;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.MatchReadService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;

/** Enqueues committed outbox rows before marking them relayed; delivery rows remain the replay authority. */
@Service
public class OutboxDispatchService {
    private static final int BATCH_SIZE=128;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final MatchReadService reads;
    private final RealtimeSessionRegistry registry;
    public OutboxDispatchService(JdbcTemplate jdbc,ObjectMapper mapper,MatchReadService reads,RealtimeSessionRegistry registry){
        this.jdbc=jdbc;this.mapper=mapper;this.reads=reads;this.registry=registry;
    }
    @Transactional
    public int dispatchBatch(){
        List<PendingEvent> pending=jdbc.query("select id,match_id,seq,payload::text as payload from match_event_outbox where published_at is null order by match_id,seq limit ? for update skip locked",
                (rs,row)->new PendingEvent(rs.getObject("id",UUID.class),rs.getString("match_id"),rs.getLong("seq"),rs.getString("payload")),BATCH_SIZE);
        for(PendingEvent item:pending){
            BallEvent event=decode(item);
            registry.publish(event); // Only bounded local queue operations; network writes happen on separate workers.
            jdbc.update("update match_event_outbox set published_at=now(),attempts=attempts+1 where id=? and published_at is null",item.id());
        }
        return pending.size();
    }
    private BallEvent decode(PendingEvent item){
        try{
            JsonNode payload=mapper.readTree(item.payload());
            if(payload.hasNonNull("createdAt")&&payload.has("over")&&payload.has("ball")&&payload.has("legalBalls"))
                return mapper.treeToValue(payload,BallEvent.class);
            // KL-005 rows have a compact payload. Rebuild their public event from the durable delivery ledger.
            return BallEvent.from(reads.ball(item.matchId(),item.seq()));
        }catch(Exception failure){throw new IllegalStateException("Unable to reconstruct committed ball event "+item.matchId()+"/"+item.seq(),failure);}
    }
    private record PendingEvent(UUID id,String matchId,long seq,String payload) { }
}
