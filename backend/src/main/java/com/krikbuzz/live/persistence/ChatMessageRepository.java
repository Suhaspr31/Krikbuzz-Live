package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> { }
