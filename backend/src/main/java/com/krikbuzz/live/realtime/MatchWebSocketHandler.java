package com.krikbuzz.live.realtime;

import tools.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Qualifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class MatchWebSocketHandler extends TextWebSocketHandler {
    private static final Logger log=LoggerFactory.getLogger(MatchWebSocketHandler.class);
    private final RealtimeSessionRegistry registry;
    private final WebSocketReplayService replay;
    private final ObjectMapper mapper;
    private final Executor realtimeSendExecutor;
    private final ConcurrentHashMap<String, RealtimeClient> clients = new ConcurrentHashMap<>();
    public MatchWebSocketHandler(RealtimeSessionRegistry registry, WebSocketReplayService replay, ObjectMapper mapper, @Qualifier("realtimeSendExecutor") Executor realtimeSendExecutor) {
        this.registry=registry; this.replay=replay; this.mapper=mapper; this.realtimeSendExecutor=realtimeSendExecutor;
    }
    @Override public void afterConnectionEstablished(WebSocketSession session) {
        String matchId=(String)session.getAttributes().get(MatchWebSocketHandshakeInterceptor.MATCH_ID);
        long since=(Long)session.getAttributes().get(MatchWebSocketHandshakeInterceptor.SINCE);
        AtomicReference<RealtimeClient> reference=new AtomicReference<>();
        RealtimeClient client=new RealtimeClient(matchId,since,session,mapper,realtimeSendExecutor,()->{
            RealtimeClient current=reference.get();
            if(current!=null){clients.remove(session.getId(),current);registry.unregister(matchId,current);}
        });
        reference.set(client);
        clients.put(session.getId(),client);
        if(!registry.register(matchId,client)) { client.close(CloseStatus.SERVICE_RESTARTED); return; }
        replay.start(client,matchId,since);
    }
    @Override protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        close(session,new CloseStatus(1008,"Server-to-client endpoint; inbound commands are not supported"));
    }
    @Override protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        close(session,new CloseStatus(1008,"Binary commands are not supported"));
    }
    @Override public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("WebSocket transport failed for session {}",session.getId(),exception);
        close(session,new CloseStatus(1011,"WebSocket transport error"));
    }
    @Override public void afterConnectionClosed(WebSocketSession session, CloseStatus status) { close(session,status); }
    public int activeClients() { return clients.size(); }
    private void close(WebSocketSession session,CloseStatus status){
        RealtimeClient client=clients.get(session.getId());
        if(client!=null) client.close(status);
        else try { if(session.isOpen())session.close(status); } catch(Exception failure) { log.debug("WebSocket close failed for session {}",session.getId(),failure); }
    }
}
