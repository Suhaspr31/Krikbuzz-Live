package com.krikbuzz.live.prediction;

import com.krikbuzz.live.domain.AppUser;
import com.krikbuzz.live.domain.CricketMatch;
import com.krikbuzz.live.domain.InningsState;
import com.krikbuzz.live.domain.InningsStatus;
import com.krikbuzz.live.domain.MatchCycle;
import com.krikbuzz.live.domain.CycleStatus;
import com.krikbuzz.live.domain.Prediction;
import com.krikbuzz.live.domain.PredictionState;
import com.krikbuzz.live.match.MatchScoringService;
import com.krikbuzz.live.persistence.AppUserRepository;
import com.krikbuzz.live.persistence.CricketMatchRepository;
import com.krikbuzz.live.persistence.DeliveryRecordRepository;
import com.krikbuzz.live.persistence.InningsStateRepository;
import com.krikbuzz.live.persistence.MatchCycleRepository;
import com.krikbuzz.live.persistence.PredictionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
public class PredictionService {
    private final CricketMatchRepository matches;
    private final MatchCycleRepository cycles;
    private final InningsStateRepository innings;
    private final DeliveryRecordRepository deliveries;
    private final PredictionRepository predictions;
    private final AppUserRepository users;
    private final JdbcTemplate jdbc;

    public PredictionService(CricketMatchRepository matches, MatchCycleRepository cycles,
                             InningsStateRepository innings, DeliveryRecordRepository deliveries,
                             PredictionRepository predictions, AppUserRepository users, JdbcTemplate jdbc) {
        this.matches = matches;
        this.cycles = cycles;
        this.innings = innings;
        this.deliveries = deliveries;
        this.predictions = predictions;
        this.users = users;
        this.jdbc = jdbc;
    }

    @Transactional
    public PredictionResponse submit(String matchId, UUID userId, PredictionRequest request) {
        // Scoring takes this same row lock before it calculates or commits the next delivery.
        CricketMatch match = matches.findByIdForUpdate(matchId)
                .orElseThrow(() -> new MatchScoringService.MatchNotFoundException(matchId));
        MatchCycle cycle = cycles.findTopByMatchIdOrderByCycleNumberDesc(matchId)
                .orElseThrow(() -> new PredictionConflictException("No match cycle is open for predictions"));
        if (cycle.getStatus() == CycleStatus.COMPLETE || match.getStatus() == com.krikbuzz.live.domain.MatchStatus.COMPLETE) {
            throw new PredictionConflictException("The current match cycle is complete");
        }
        if (request.cycle() != null && request.cycle() != cycle.getCycleNumber()) {
            throw new PredictionConflictException("Prediction cycle is stale or not current");
        }

        InningsState current = innings.findTopByCycleIdOrderByInningsNumberDesc(cycle.getId())
                .orElseThrow(() -> new PredictionConflictException("No innings is open for predictions"));
        if (request.innings() != current.getInningsNumber()) {
            throw new PredictionConflictException("Predictions are accepted only for the current innings");
        }
        if (current.getStatus() != InningsStatus.READY && current.getStatus() != InningsStatus.LIVE) {
            throw new PredictionConflictException("The target innings is already complete");
        }
        int currentOver = current.getLegalBalls() / 6;
        if (request.over() < currentOver ||
                (request.over() == currentOver && deliveries.existsByInningsIdAndOverNumber(current.getId(), request.over()))) {
            throw new PredictionConflictException("Predictions close when the first delivery of the target over is committed");
        }

        AppUser user = users.findById(userId).orElseThrow(() -> new PredictionConflictException("Authenticated user no longer exists"));
        if (predictions.existsByUser_IdAndCycle_IdAndInnings_IdAndTargetOver(userId, cycle.getId(), current.getId(), request.over())) {
            throw new PredictionConflictException("A prediction already exists for this cycle, innings and over");
        }
        try {
            Prediction saved = predictions.saveAndFlush(new Prediction(user, match, cycle, current, request.over(), request.bucket()));
            return new PredictionResponse(saved.getId(), matchId, cycle.getCycleNumber(), current.getInningsNumber(),
                    saved.getTargetOver(), saved.getBucket(), saved.getCreatedAt(), PredictionState.OPEN, null, null);
        } catch (DataIntegrityViolationException duplicateRace) {
            throw new PredictionConflictException("A prediction already exists for this cycle, innings and over");
        }
    }

    @Transactional(readOnly = true)
    public java.util.List<PredictionResponse> mine(String matchId, UUID userId) {
        if (!matches.existsById(matchId)) throw new MatchScoringService.MatchNotFoundException(matchId);
        return jdbc.query("select p.id,p.match_id,c.cycle_number,i.innings_number,p.target_over,p.bucket,p.created_at,p.state," +
                        "a.points,a.actual_bucket from prediction p join match_cycle c on c.id=p.cycle_id " +
                        "join innings_state i on i.id=p.innings_id left join prediction_award a on a.prediction_id=p.id " +
                        "where p.match_id=? and p.user_id=? order by c.cycle_number desc,i.innings_number,p.target_over,p.created_at",
                (rs, row) -> new PredictionResponse(rs.getObject("id", UUID.class), rs.getString("match_id"),
                        rs.getInt("cycle_number"), rs.getInt("innings_number"), rs.getInt("target_over"),
                        com.krikbuzz.live.domain.PredictionBucket.fromValue(rs.getString("bucket")),
                        rs.getTimestamp("created_at").toInstant(),
                        com.krikbuzz.live.domain.PredictionState.valueOf(rs.getString("state")),
                        nullableShort(rs.getObject("points")), rs.getString("actual_bucket") == null ? null :
                        com.krikbuzz.live.domain.PredictionBucket.fromValue(rs.getString("actual_bucket"))), matchId, userId);
    }

    private static Short nullableShort(Object value) {
        return value == null ? null : ((Number) value).shortValue();
    }
}
