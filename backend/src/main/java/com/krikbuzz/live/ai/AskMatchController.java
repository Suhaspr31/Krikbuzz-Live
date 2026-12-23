package com.krikbuzz.live.ai;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.UUID;

@RestController
@RequestMapping("/api/matches/{matchId}/ask")
public class AskMatchController {
    private final AskMatchService ask;
    public AskMatchController(AskMatchService ask) { this.ask = ask; }
    @PostMapping public AskResponse ask(@PathVariable String matchId, @AuthenticationPrincipal Jwt jwt,
                                        @Valid @RequestBody AskRequest request) {
        return ask.ask(matchId, UUID.fromString(jwt.getSubject()), request.question());
    }
}
