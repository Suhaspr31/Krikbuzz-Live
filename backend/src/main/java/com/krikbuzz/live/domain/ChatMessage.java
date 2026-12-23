package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
@Entity @Table(name = "chat_message")
public class ChatMessage {
    @Id private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "match_id", nullable = false) private CricketMatch match;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "cycle_id", nullable = false) private MatchCycle cycle;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id", nullable = false) private AppUser user;
    @Column(name = "chat_seq", nullable = false, updatable = false) private long chatSeq;
    @Column(nullable = false, length = 1000) private String text;
    @Enumerated(EnumType.STRING) @Column(name = "moderation_status", nullable = false, length = 20) private ModerationStatus moderationStatus;
    @Column(name = "moderation_provider", length = 80) private String moderationProvider;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    protected ChatMessage() { }
    public ChatMessage(CricketMatch match, MatchCycle cycle, AppUser user, long chatSeq, String text, ModerationStatus moderationStatus, String provider) {
        this.match = match; this.cycle = cycle; this.user = user; this.text = text;
        this.chatSeq = chatSeq;
        this.moderationStatus = moderationStatus; this.moderationProvider = provider;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
    public UUID getId() { return id; }
    public CricketMatch getMatch() { return match; }
    public MatchCycle getCycle() { return cycle; }
    public AppUser getUser() { return user; }
    public long getChatSeq() { return chatSeq; }
    public String getText() { return text; }
    public ModerationStatus getModerationStatus() { return moderationStatus; }
    public String getModerationProvider() { return moderationProvider; }
    public Instant getCreatedAt() { return createdAt; }
}
