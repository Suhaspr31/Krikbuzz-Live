package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.InningsState;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
import java.util.Optional;
public interface InningsStateRepository extends JpaRepository<InningsState, UUID> {
    Optional<InningsState> findTopByCycleIdOrderByInningsNumberDesc(UUID cycleId);
    Optional<InningsState> findByCycleIdAndInningsNumber(UUID cycleId, short inningsNumber);
}
