package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.Team;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface TeamRepository extends JpaRepository<Team, UUID> { }
