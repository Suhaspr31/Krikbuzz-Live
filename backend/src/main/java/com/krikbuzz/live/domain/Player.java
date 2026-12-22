package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import org.hibernate.annotations.UuidGenerator;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name = "player")
public class Player {
    @Id @UuidGenerator private UUID id;
    @Column(name = "display_name", nullable = false, length = 120) private String displayName;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    protected Player() { }
    public Player(String displayName) { this.displayName = displayName; this.createdAt = Instant.now(); }
    public UUID getId() { return id; }
    public String getDisplayName() { return displayName; }
}
