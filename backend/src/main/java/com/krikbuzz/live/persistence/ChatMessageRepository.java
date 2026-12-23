package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.UUID;
public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {
    boolean existsByMatch_IdAndUser_IdAndTextAndCreatedAtAfter(String matchId, UUID userId, String text, Instant since);
}
