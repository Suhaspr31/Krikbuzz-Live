package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.DeliveryRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface DeliveryRecordRepository extends JpaRepository<DeliveryRecord, UUID> { long countByMatchId(String matchId); }
