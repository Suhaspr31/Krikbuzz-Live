package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.PredictionAward;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface PredictionAwardRepository extends JpaRepository<PredictionAward, UUID> { }
