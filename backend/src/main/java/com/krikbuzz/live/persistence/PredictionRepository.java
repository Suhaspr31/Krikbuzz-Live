package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.Prediction;
import com.krikbuzz.live.domain.PredictionState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.UUID;
public interface PredictionRepository extends JpaRepository<Prediction, UUID> {
    boolean existsByUser_IdAndCycle_IdAndInnings_IdAndTargetOver(UUID userId, UUID cycleId, UUID inningsId, int targetOver);
    List<Prediction> findByInnings_IdAndStateOrderByTargetOverAscCreatedAtAsc(UUID inningsId, PredictionState state);

    @Query("select distinct p.match.id from Prediction p where p.state = :state order by p.match.id")
    List<String> findDistinctMatchIdsByState(@Param("state") PredictionState state);

    @Query("select distinct p.innings.id from Prediction p where p.match.id = :matchId and p.state = :state order by p.innings.id")
    List<UUID> findDistinctInningsIdsByMatchIdAndState(@Param("matchId") String matchId, @Param("state") PredictionState state);
}
