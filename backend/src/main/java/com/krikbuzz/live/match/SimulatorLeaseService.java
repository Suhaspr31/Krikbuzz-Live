package com.krikbuzz.live.match;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.util.UUID;

/** PostgreSQL-backed ownership lease. UUID is bound with PostgreSQL's native UUID type. */
@Service
public class SimulatorLeaseService {
    private final JdbcTemplate jdbc;
    public SimulatorLeaseService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public boolean acquire(String matchId, UUID ownerId, Duration duration) {
        if (duration == null || duration.isZero() || duration.isNegative()) throw new IllegalArgumentException("Lease duration must be positive");
        // SELECT avoids a foreign-key violation if an operator removed the demo match during runtime.
        return jdbc.update("insert into simulator_lease(match_id,owner_id,lease_until,generation) " +
                        "select m.id, ?, now()+(? * interval '1 millisecond'),1 from cricket_match m where m.id=? " +
                        "on conflict(match_id) do update set owner_id=excluded.owner_id, lease_until=excluded.lease_until, " +
                        "generation=case when simulator_lease.owner_id=excluded.owner_id then simulator_lease.generation else simulator_lease.generation+1 end, updated_at=now() " +
                        "where simulator_lease.owner_id=excluded.owner_id or simulator_lease.lease_until<=now()",
                ownerId, duration.toMillis(), matchId) > 0;
    }

    public boolean ownsUnexpiredLease(String matchId, UUID ownerId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from simulator_lease where match_id=? and owner_id=? and lease_until>now())",
                Boolean.class, matchId, ownerId));
    }
}
