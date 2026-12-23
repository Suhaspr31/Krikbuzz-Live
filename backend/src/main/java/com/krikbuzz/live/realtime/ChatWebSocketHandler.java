package com.krikbuzz.live.realtime;

import com.krikbuzz.live.chat.ChatHistoryStore;
import com.krikbuzz.live.chat.ChatMessageDto;
import com.krikbuzz.live.chat.ChatRealtimeClient;
import com.krikbuzz.live.chat.ChatSessionRegistry;
import com.krikbuzz.live.chat.ChatService;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {
    private static final Logger log = LoggerFactory.getLogger(ChatWebSocketHandler.class);
    private static final int PAGE_SIZE = 128;
    private final ChatSessionRegistry registry;
    private final ChatHistoryStore history;
    private final ChatService chat;
    private final ObjectMapper mapper;
    private final Executor sender;
    private final int maxReplayMessages;
    private final ConcurrentHashMap<String, ChatRealtimeClient> clients = new ConcurrentHashMap<>();

    public ChatWebSocketHandler(ChatSessionRegistry registry, ChatHistoryStore history, ChatService chat,
                                ObjectMapper mapper, @Qualifier("realtimeSendExecutor") Executor sender,
                                @Value("${app.chat.max-replay-messages:128}") int maxReplayMessages) {
        if (maxReplayMessages < 1 || maxReplayMessages > 128) throw new IllegalArgumentException("Chat replay limit must be between 1 and 128");
        this.registry = registry; this.history = history; this.chat = chat; this.mapper = mapper;
        this.sender = sender; this.maxReplayMessages = maxReplayMessages;
    }

    @Override public void afterConnectionEstablished(WebSocketSession session) {
        String matchId = (String) session.getAttributes().get(ChatWebSocketHandshakeInterceptor.MATCH_ID);
        Long requested = (Long) session.getAttributes().get(ChatWebSocketHandshakeInterceptor.SINCE);
        AtomicReference<ChatRealtimeClient> reference = new AtomicReference<>();
        ChatRealtimeClient client = new ChatRealtimeClient(matchId, session, mapper, sender, () -> {
            ChatRealtimeClient current = reference.get();
            if (current != null) { clients.remove(session.getId(), current); registry.unregister(matchId, current); }
        });
        reference.set(client);
        clients.put(session.getId(), client);
        if (!registry.register(matchId, client)) { client.close(new CloseStatus(1013, "Chat session capacity reached")); return; }
        try {
            long boundary = chat.latestSequence(matchId);
            long cursor = requested == null ? boundary : requested;
            if (cursor > boundary) { client.close(new CloseStatus(1008, "Chat cursor is ahead of history")); return; }
            if (history.countBetween(matchId, cursor, boundary) > maxReplayMessages) {
                client.close(new CloseStatus(1013, "Catch up using REST chat history, then reconnect")); return;
            }
            client.beginReplay(cursor, boundary);
            long replayCursor = cursor;
            while (replayCursor < boundary && !client.isClosed()) {
                var page = history.afterThrough(matchId, replayCursor, boundary, PAGE_SIZE);
                if (page.isEmpty()) { client.close(CloseStatus.SERVICE_RESTARTED); return; }
                for (ChatMessageDto message : page) {
                    if (!client.offerReplay(message)) return;
                    replayCursor = message.chatSeq();
                }
            }
            client.finishReplay(boundary);
        } catch (RuntimeException failure) {
            log.warn("Chat replay failed for match {}", matchId, failure);
            client.close(CloseStatus.SERVER_ERROR);
        }
    }

    @Override protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        close(session, new CloseStatus(1008, "Chat endpoint is server-to-client; submit messages over authenticated REST"));
    }
    @Override protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        close(session, new CloseStatus(1008, "Binary chat commands are not supported"));
    }
    @Override public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("Chat WebSocket transport failed for session {}", session.getId(), exception);
        close(session, new CloseStatus(1011, "Chat WebSocket transport error"));
    }
    @Override public void afterConnectionClosed(WebSocketSession session, CloseStatus status) { close(session, status); }
    public int activeClients() { return clients.size(); }
    private void close(WebSocketSession session, CloseStatus status) {
        ChatRealtimeClient client = clients.get(session.getId());
        if (client != null) client.close(status);
        else try { if (session.isOpen()) session.close(status); } catch (Exception ignored) { }
    }
}
