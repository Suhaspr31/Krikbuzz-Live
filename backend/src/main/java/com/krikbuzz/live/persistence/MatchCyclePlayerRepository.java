package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.MatchCyclePlayer;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
import java.util.List;
public interface MatchCyclePlayerRepository extends JpaRepository<MatchCyclePlayer, UUID> {
    List<MatchCyclePlayer> findByCycleIdAndTeamIdOrderByShirtNumber(UUID cycleId, UUID teamId);
}
