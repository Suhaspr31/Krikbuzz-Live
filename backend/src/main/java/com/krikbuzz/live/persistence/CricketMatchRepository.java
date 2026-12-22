package com.krikbuzz.live.persistence;
import com.krikbuzz.live.domain.CricketMatch;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
public interface CricketMatchRepository extends JpaRepository<CricketMatch, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from CricketMatch m where m.id = :id")
    Optional<CricketMatch> findByIdForUpdate(@Param("id") String id);
}
