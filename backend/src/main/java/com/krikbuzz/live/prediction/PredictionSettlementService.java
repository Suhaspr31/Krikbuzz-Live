package com.krikbuzz.live.prediction;

import com.krikbuzz.live.domain.InningsState;
import com.krikbuzz.live.domain.InningsStatus;
import com.krikbuzz.live.domain.Prediction;
import com.krikbuzz.live.domain.PredictionAward;
import com.krikbuzz.live.domain.PredictionBucket;
import com.krikbuzz.live.domain.PredictionState;
import com.krikbuzz.live.match.MatchScoringService;
import com.krikbuzz.live.persistence.CricketMatchRepository;
import com.krikbuzz.live.persistence.InningsStateRepository;
import com.krikbuzz.live.persistence.PredictionAwardRepository;
import com.krikbuzz.live.persistence.PredictionRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Settlement is part of the scoring transaction and prediction state is backed by PostgreSQL. */
@Service
public class PredictionSettlementService {
    private final CricketMatchRepository matches;
    private final InningsStateRepository innings;
    private final PredictionRepository predictions;
    private final PredictionAwardRepository awards;
    private final JdbcTemplate jdbc;

    public PredictionSettlementService(CricketMatchRepository matches, InningsStateRepository innings,
                                       PredictionRepository predictions, PredictionAwardRepository awards,
                                       JdbcTemplate jdbc) {
        this.matches = matches;
        this.innings = innings;
        this.predictions = predictions;
        this.awards = awards;
        this.jdbc = jdbc;
    }

    @Transactional
    public void afterDelivery(UUID inningsId, int currentOver, boolean overComplete, boolean inningsComplete) {
        if (!overComplete && !inningsComplete) return;
        InningsState state = innings.findById(inningsId).orElseThrow();
        matches.findByIdForUpdate(state.getCycle().getMatch().getId()).orElseThrow();
        settleOpen(state, currentOver, inningsComplete);
    }

    /** Startup repair for an unfinished settlement left by older or manually interrupted deployments. */
    @Transactional
    public int reconcileUnfinished() {
        int repaired = 0;
        for (String matchId : predictions.findDistinctMatchIdsByState(PredictionState.OPEN)) {
            if (matches.findByIdForUpdate(matchId).isEmpty()) continue;
            List<UUID> inningsIds = predictions.findDistinctInningsIdsByMatchIdAndState(matchId, PredictionState.OPEN);
            for (UUID inningsId : inningsIds) {
                InningsState state = innings.findById(inningsId).orElse(null);
                if (state != null) repaired += settleOpen(state, Integer.MAX_VALUE, isTerminal(state.getStatus()));
            }
        }
        return repaired;
    }

    private int settleOpen(InningsState state, int throughOver, boolean inningsComplete) {
        List<Prediction> open = predictions.findByInnings_IdAndStateOrderByTargetOverAscCreatedAtAsc(state.getId(), PredictionState.OPEN);
        Map<Integer, OverFacts> factsByOver = new HashMap<>();
        int settled = 0;
        for (Prediction prediction : open) {
            int targetOver = prediction.getTargetOver();
            if (!inningsComplete && targetOver > throughOver) continue;
            OverFacts facts = factsByOver.computeIfAbsent(targetOver, over -> facts(state.getId(), over));
            if (facts.deliveries() == 0) {
                if (inningsComplete) {
                    prediction.markVoid();
                    predictions.save(prediction);
                }
                continue;
            }
            if (!inningsComplete && facts.legalDeliveries() < 6) continue;
            if (awards.existsByPredictionId(prediction.getId())) {
                prediction.markSettled();
                predictions.save(prediction);
                settled++;
                continue;
            }
            PredictionBucket actual = PredictionBucket.forRuns(facts.totalRuns());
            short points = (short) prediction.getBucket().pointsFor(actual);
            awards.saveAndFlush(new PredictionAward(prediction, points, actual));
            prediction.markSettled();
            predictions.save(prediction);
            settled++;
        }
        return settled;
    }

    private OverFacts facts(UUID inningsId, int over) {
        return jdbc.queryForObject("select count(*) as delivery_count, coalesce(sum(total_runs),0) as total_runs, " +
                        "count(*) filter (where legal_delivery) as legal_deliveries " +
                        "from delivery_record where innings_id=? and over_number=?",
                (rs, row) -> new OverFacts(rs.getLong("delivery_count"), rs.getInt("total_runs"), rs.getInt("legal_deliveries")),
                inningsId, over);
    }

    private static boolean isTerminal(InningsStatus status) {
        return status == InningsStatus.COMPLETE || status == InningsStatus.DECLARED || status == InningsStatus.ABANDONED;
    }

    private record OverFacts(long deliveries, int totalRuns, int legalDeliveries) { }
}
