package com.krikbuzz.live.realtime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import java.util.Arrays;

@Configuration
@EnableWebSocket
public class RealtimeWebSocketConfiguration implements WebSocketConfigurer {
    private final MatchWebSocketHandler handler;
    private final MatchWebSocketHandshakeInterceptor handshake;
    private final ChatWebSocketHandler chatHandler;
    private final ChatWebSocketHandshakeInterceptor chatHandshake;
    private final String[] origins;
    public RealtimeWebSocketConfiguration(MatchWebSocketHandler handler,MatchWebSocketHandshakeInterceptor handshake,
            ChatWebSocketHandler chatHandler, ChatWebSocketHandshakeInterceptor chatHandshake,
            @Value("${app.websocket.allowed-origins:${CORS_ALLOWED_ORIGINS:http://localhost:5173}}") String configuredOrigins){
        this.handler=handler;this.handshake=handshake;this.chatHandler=chatHandler;this.chatHandshake=chatHandshake;
        this.origins=Arrays.stream(configuredOrigins.split(",")).map(String::trim).filter(s->!s.isEmpty()).toArray(String[]::new);
        if(origins.length==0||Arrays.asList(origins).contains("*"))throw new IllegalArgumentException("Configure explicit WebSocket origins; wildcard origins are not allowed");
    }
    @Override public void registerWebSocketHandlers(WebSocketHandlerRegistry registry){
        registry.addHandler(handler,"/ws").addInterceptors(handshake).setAllowedOrigins(origins);
        registry.addHandler(chatHandler,"/ws/chat").addInterceptors(chatHandshake).setAllowedOrigins(origins);
    }
}
