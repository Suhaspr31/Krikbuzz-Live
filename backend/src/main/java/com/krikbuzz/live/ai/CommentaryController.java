package com.krikbuzz.live.ai;

import com.krikbuzz.live.match.MatchScoringService;
import com.krikbuzz.live.persistence.CricketMatchRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/matches/{matchId}/commentary")
public class CommentaryController {
    private final CricketMatchRepository matches;
    private final AiCommentaryStore store;
    public CommentaryController(CricketMatchRepository matches, AiCommentaryStore store) { this.matches = matches; this.store = store; }
    @GetMapping public CommentaryPage page(@PathVariable String matchId, @RequestParam(required = false) Long before,
                                            @RequestParam(defaultValue = "50") int limit) {
        if (!matches.existsById(matchId)) throw new MatchScoringService.MatchNotFoundException(matchId);
        return store.page(matchId, before, limit);
    }
}
