package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import org.hibernate.annotations.UuidGenerator;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name = "match_cycle_player", uniqueConstraints = @UniqueConstraint(name = "uq_cycle_player", columnNames = {"cycle_id", "player_id"}))
public class MatchCyclePlayer {
    @Id @UuidGenerator private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "cycle_id", nullable = false) private MatchCycle cycle;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "player_id", nullable = false) private Player player;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "team_id", nullable = false) private Team team;
    @Column(name = "shirt_number") private Short shirtNumber;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    protected MatchCyclePlayer() { }
    public MatchCyclePlayer(MatchCycle cycle, Player player, Team team, Short shirtNumber) {
        this.cycle = cycle; this.player = player; this.team = team; this.shirtNumber = shirtNumber; this.createdAt = Instant.now();
    }
    public Player getPlayer() { return player; }
    public Short getShirtNumber() { return shirtNumber; }
}
