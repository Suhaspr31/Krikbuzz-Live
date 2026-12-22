package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.Player;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface PlayerRepository extends JpaRepository<Player, UUID> { }
