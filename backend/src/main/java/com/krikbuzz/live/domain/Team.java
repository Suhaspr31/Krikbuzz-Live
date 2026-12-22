package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import org.hibernate.annotations.UuidGenerator;
import java.util.UUID;
@Entity @Table(name = "team")
public class Team {
    @Id @UuidGenerator private UUID id;
    @Column(nullable = false, unique = true, length = 100) private String name;
    @Column(name = "short_name", nullable = false, unique = true, length = 12) private String shortName;
    protected Team() { }
    public Team(String name, String shortName) { this.name = name; this.shortName = shortName; }
    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getShortName() { return shortName; }
}
