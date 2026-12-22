package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.MatchEventOutbox;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface MatchEventOutboxRepository extends JpaRepository<MatchEventOutbox, UUID> { long countByMatchId(String matchId); }
