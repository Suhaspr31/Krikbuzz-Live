package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.InningsState;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface InningsStateRepository extends JpaRepository<InningsState, UUID> { }
