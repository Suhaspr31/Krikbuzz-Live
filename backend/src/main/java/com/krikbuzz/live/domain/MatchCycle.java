package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import org.hibernate.annotations.UuidGenerator;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name = "match_cycle", uniqueConstraints = @UniqueConstraint(name = "uq_match_cycle_number", columnNames = {"match_id", "cycle_number"}))
public class MatchCycle {
    @Id @UuidGenerator private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "match_id", nullable = false) private CricketMatch match;
    @Column(name = "cycle_number", nullable = false) private int cycleNumber;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private CycleStatus status = CycleStatus.READY;
    @Column(name = "started_at") private Instant startedAt;
    @Column(name = "completed_at") private Instant completedAt;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    protected MatchCycle() { }
    public MatchCycle(CricketMatch match, int cycleNumber) { this.match = match; this.cycleNumber = cycleNumber; this.createdAt = Instant.now(); }
    public UUID getId() { return id; }
    public CricketMatch getMatch() { return match; }
    public int getCycleNumber() { return cycleNumber; }
    public CycleStatus getStatus() { return status; }
    public void start() { this.status = CycleStatus.LIVE; if (startedAt == null) startedAt = Instant.now(); }
    public void complete() { this.status = CycleStatus.COMPLETE; this.completedAt = Instant.now(); }
}
