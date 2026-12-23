package com.krikbuzz.live.realtime;

import com.krikbuzz.live.chat.ChatService;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;
import java.util.Map;
import java.util.Set;

@Component
public class ChatWebSocketHandshakeInterceptor implements HandshakeInterceptor {
    public static final String MATCH_ID = "krikbuzz.chat.matchId";
    public static final String SINCE = "krikbuzz.chat.since";
    private static final Set<String> ALLOWED_PARAMS = Set.of("matchId", "since");
    private final ChatService chat;
    public ChatWebSocketHandshakeInterceptor(ChatService chat) { this.chat = chat; }

    @Override public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                              WebSocketHandler handler, Map<String, Object> attributes) {
        var params = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams();
        for (String name : params.keySet()) {
            if (!ALLOWED_PARAMS.contains(name)) return reject(response, HttpStatus.BAD_REQUEST, "unsupported_query_parameter");
            if (params.get(name).size() != 1) return reject(response, HttpStatus.BAD_REQUEST, "duplicate_query_parameter");
        }
        String matchId = params.getFirst("matchId");
        if (matchId == null || !matchId.matches("[A-Za-z0-9_-]{1,80}")) return reject(response, HttpStatus.BAD_REQUEST, "invalid_match_id");
        Long since = null;
        String rawSince = params.getFirst("since");
        if (rawSince != null) {
            try {
                if (!rawSince.matches("[0-9]{1,19}")) throw new NumberFormatException();
                since = Long.parseLong(rawSince);
            } catch (NumberFormatException invalid) { return reject(response, HttpStatus.BAD_REQUEST, "invalid_chat_cursor"); }
        }
        try {
            if (since != null && since > chat.latestSequence(matchId)) return reject(response, HttpStatus.BAD_REQUEST, "cursor_ahead_of_chat");
            if (since == null) chat.latestSequence(matchId);
        } catch (com.krikbuzz.live.match.MatchScoringService.MatchNotFoundException missing) {
            return reject(response, HttpStatus.NOT_FOUND, "unknown_match");
        }
        attributes.put(MATCH_ID, matchId);
        attributes.put(SINCE, since);
        return true;
    }

    @Override public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                         WebSocketHandler handler, Exception exception) { }
    private boolean reject(ServerHttpResponse response, HttpStatus status, String code) {
        response.setStatusCode(status);
        response.getHeaders().set("X-Krikbuzz-WebSocket-Error", code);
        return false;
    }
}
