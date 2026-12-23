package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.DeliveryRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface DeliveryRecordRepository extends JpaRepository<DeliveryRecord, UUID> {
    long countByMatchId(String matchId);
    long countByInningsIdAndOverNumber(UUID inningsId, int overNumber);
    boolean existsByInningsIdAndOverNumber(UUID inningsId, int overNumber);
    java.util.List<DeliveryRecord> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long seq, org.springframework.data.domain.Pageable pageable);
}
