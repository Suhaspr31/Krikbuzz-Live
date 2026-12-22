package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.MatchCycle;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
import java.util.Optional;
public interface MatchCycleRepository extends JpaRepository<MatchCycle, UUID> {
    Optional<MatchCycle> findTopByMatchIdOrderByCycleNumberDesc(String matchId);
}
