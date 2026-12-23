package com.krikbuzz.live.chat;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.util.UUID;

@RestController
@RequestMapping("/api/matches/{matchId}/chat")
public class ChatController {
    private final ChatService chat;
    public ChatController(ChatService chat) { this.chat = chat; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ChatMessageDto send(@PathVariable String matchId, @AuthenticationPrincipal Jwt jwt,
                               @Valid @RequestBody ChatRequest request) {
        return chat.send(matchId, UUID.fromString(jwt.getSubject()), request);
    }

    @GetMapping
    public ChatHistoryPage history(@PathVariable String matchId,
                                   @RequestParam(required = false) Long before,
                                   @RequestParam(defaultValue = "50") int limit) {
        return chat.history(matchId, before, limit);
    }
}
