package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name = "cricket_match")
public class CricketMatch {
    @Id @Column(length = 80) private String id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "home_team_id", nullable = false) private Team homeTeam;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "away_team_id", nullable = false) private Team awayTeam;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private MatchStatus status = MatchStatus.SCHEDULED;
    @Column(name = "last_seq", nullable = false) private long lastSeq;
    @Version private long version;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    protected CricketMatch() { }
    public CricketMatch(String id, Team homeTeam, Team awayTeam) {
        this.id = id; this.homeTeam = homeTeam; this.awayTeam = awayTeam;
        this.createdAt = Instant.now(); this.updatedAt = this.createdAt;
    }
    public long allocateNextSequence() { return ++lastSeq; }
    public String getId() { return id; }
    public long getLastSeq() { return lastSeq; }
    public MatchStatus getStatus() { return status; }
    public Team getHomeTeam() { return homeTeam; }
    public Team getAwayTeam() { return awayTeam; }
    public void setStatus(MatchStatus status) { this.status = status; this.updatedAt = Instant.now(); }
}
