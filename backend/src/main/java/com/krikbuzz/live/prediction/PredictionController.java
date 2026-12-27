package com.krikbuzz.live.prediction;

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
@RequestMapping("/api/matches/{matchId}")
public class PredictionController {
    private final PredictionService predictions;
    private final LeaderboardQueryService leaderboard;
    private final PredictionWindowService windows;
    public PredictionController(PredictionService predictions, LeaderboardQueryService leaderboard, PredictionWindowService windows) {
        this.predictions = predictions;
        this.leaderboard = leaderboard;
        this.windows = windows;
    }

    @GetMapping("/prediction-window")
    public PredictionWindow predictionWindow(@PathVariable String matchId) {
        return windows.current(matchId);
    }

    @PostMapping("/predictions")
    @ResponseStatus(HttpStatus.CREATED)
    public PredictionResponse submit(@PathVariable String matchId, @AuthenticationPrincipal Jwt jwt,
                                     @Valid @RequestBody PredictionRequest request) {
        return predictions.submit(matchId, UUID.fromString(jwt.getSubject()), request);
    }

    @GetMapping("/predictions/me")
    public java.util.List<PredictionResponse> mine(@PathVariable String matchId, @AuthenticationPrincipal Jwt jwt) {
        return predictions.mine(matchId, UUID.fromString(jwt.getSubject()));
    }

    @GetMapping("/leaderboard")
    public LeaderboardResponse leaderboard(@PathVariable String matchId,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "50") int size) {
        if (page < 0 || size < 1 || size > 100) throw new IllegalArgumentException("page must be nonnegative and size must be between 1 and 100");
        return leaderboard.page(matchId, page, size);
    }

    @GetMapping("/leaderboard/me")
    public LeaderboardMeResponse mineOnLeaderboard(@PathVariable String matchId, @AuthenticationPrincipal Jwt jwt) {
        return leaderboard.me(matchId, UUID.fromString(jwt.getSubject()));
    }
}
