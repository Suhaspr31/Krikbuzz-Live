package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import org.hibernate.annotations.UuidGenerator;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
@Entity @Table(name = "app_user")
public class AppUser {
    @Id @UuidGenerator private UUID id;
    @Column(nullable = false, length = 320) private String email;
    @Column(name = "email_normalized", nullable = false, unique = true, length = 320) private String emailNormalized;
    @Column(name = "password_hash", nullable = false, length = 255) private String passwordHash;
    @Column(name = "display_name", nullable = false, length = 120) private String displayName;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) private UserRole role = UserRole.FAN;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    protected AppUser() { }
    public AppUser(String email, String passwordHash, String displayName, UserRole role) {
        this.email = email.trim(); this.emailNormalized = email.trim().toLowerCase(Locale.ROOT);
        this.passwordHash = passwordHash; this.displayName = displayName; this.role = role;
        this.createdAt = Instant.now(); this.updatedAt = this.createdAt;
    }
    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public String getDisplayName() { return displayName; }
    public UserRole getRole() { return role; }
    public String getPasswordHash() { return passwordHash; }
}
