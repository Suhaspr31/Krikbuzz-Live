package com.krikbuzz.live.match;

import com.krikbuzz.live.domain.CricketMatch;
import com.krikbuzz.live.persistence.CricketMatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MatchSequenceAllocator {
    private final CricketMatchRepository matches;
    public MatchSequenceAllocator(CricketMatchRepository matches) { this.matches = matches; }

    @Transactional
    public long allocateNext(String matchId) {
        CricketMatch match = matches.findByIdForUpdate(matchId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown match: " + matchId));
        long seq = match.allocateNextSequence();
        matches.flush();
        return seq;
    }
}
