package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.AiCommentary;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface AiCommentaryRepository extends JpaRepository<AiCommentary, UUID> { }
