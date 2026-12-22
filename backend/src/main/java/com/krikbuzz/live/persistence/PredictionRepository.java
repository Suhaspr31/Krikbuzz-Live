package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.Prediction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface PredictionRepository extends JpaRepository<Prediction, UUID> { }
