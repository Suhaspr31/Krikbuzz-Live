package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import org.hibernate.annotations.UuidGenerator;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name = "innings_state", uniqueConstraints = @UniqueConstraint(name = "uq_cycle_innings", columnNames = {"cycle_id", "innings_number"}))
public class InningsState {
    @Id @UuidGenerator private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "cycle_id", nullable = false) private MatchCycle cycle;
    @Column(name = "innings_number", nullable = false) private short inningsNumber;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "batting_team_id", nullable = false) private Team battingTeam;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "bowling_team_id", nullable = false) private Team bowlingTeam;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private InningsStatus status = InningsStatus.READY;
    @Column(nullable = false) private int runs;
    @Column(nullable = false) private short wickets;
    @Column(name = "legal_balls", nullable = false) private int legalBalls;
    @Column(name = "striker_slot", nullable = false) private short strikerSlot;
    @Column(name = "non_striker_slot", nullable = false) private short nonStrikerSlot = 1;
    @Column(name = "next_batter_slot", nullable = false) private short nextBatterSlot = 2;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    protected InningsState() { }
    public InningsState(MatchCycle cycle, short inningsNumber, Team battingTeam, Team bowlingTeam) {
        this.cycle = cycle; this.inningsNumber = inningsNumber; this.battingTeam = battingTeam;
        this.bowlingTeam = bowlingTeam; this.createdAt = Instant.now(); this.updatedAt = createdAt;
    }
    public UUID getId() { return id; }
    public int getRuns() { return runs; }
    public short getWickets() { return wickets; }
    public int getLegalBalls() { return legalBalls; }
    public short getStrikerSlot() { return strikerSlot; }
    public short getNonStrikerSlot() { return nonStrikerSlot; }
    public short getNextBatterSlot() { return nextBatterSlot; }
    public short getInningsNumber() { return inningsNumber; }
    public InningsStatus getStatus() { return status; }
    public MatchCycle getCycle() { return cycle; }
    public Team getBattingTeam() { return battingTeam; }
    public Team getBowlingTeam() { return bowlingTeam; }
    public void applyScore(int newRuns, short newWickets, int newLegalBalls, short striker, short nonStriker, short nextBatter) {
        this.runs = newRuns; this.wickets = newWickets; this.legalBalls = newLegalBalls;
        this.strikerSlot = striker; this.nonStrikerSlot = nonStriker; this.nextBatterSlot = nextBatter;
        this.status = InningsStatus.LIVE; this.updatedAt = Instant.now();
    }
    public void complete() { this.status = InningsStatus.COMPLETE; this.updatedAt = Instant.now(); }
    public void applyDelivery(int teamRuns, boolean legalDelivery, boolean wicket) {
        this.runs += teamRuns;
        if (legalDelivery) this.legalBalls++;
        if (wicket) this.wickets++;
        this.updatedAt = Instant.now();
    }
}
