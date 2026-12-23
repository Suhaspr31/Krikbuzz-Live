package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import org.hibernate.annotations.UuidGenerator;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name = "prediction", uniqueConstraints = @UniqueConstraint(name = "uq_prediction_user_over", columnNames = {"user_id", "cycle_id", "innings_id", "target_over"}))
public class Prediction {
    @Id @UuidGenerator private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id", nullable = false) private AppUser user;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "match_id", nullable = false) private CricketMatch match;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "cycle_id", nullable = false) private MatchCycle cycle;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "innings_id", nullable = false) private InningsState innings;
    @Column(name = "target_over", nullable = false) private int targetOver;
    @Column(nullable = false, length = 8) private PredictionBucket bucket;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) private PredictionState state = PredictionState.OPEN;
    protected Prediction() { }
    public Prediction(AppUser user, CricketMatch match, MatchCycle cycle, InningsState innings, int targetOver, PredictionBucket bucket) {
        this.user = user; this.match = match; this.cycle = cycle; this.innings = innings; this.targetOver = targetOver;
        this.bucket = bucket; this.createdAt = Instant.now();
    }
    public UUID getId() { return id; }
    public AppUser getUser() { return user; }
    public CricketMatch getMatch() { return match; }
    public MatchCycle getCycle() { return cycle; }
    public InningsState getInnings() { return innings; }
    public int getTargetOver() { return targetOver; }
    public PredictionBucket getBucket() { return bucket; }
    public Instant getCreatedAt() { return createdAt; }
    public PredictionState getState() { return state; }
    public void markSettled() {
        if (state != PredictionState.OPEN) throw new IllegalStateException("Only open predictions can be settled");
        state = PredictionState.SETTLED;
    }
    public void markVoid() {
        if (state != PredictionState.OPEN) throw new IllegalStateException("Only open predictions can be voided");
        state = PredictionState.VOID;
    }
}
