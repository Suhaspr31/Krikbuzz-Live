package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.PredictionAward;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;
public interface PredictionAwardRepository extends JpaRepository<PredictionAward, UUID> {
    boolean existsByPredictionId(UUID predictionId);
    Optional<PredictionAward> findByPredictionId(UUID predictionId);
}
