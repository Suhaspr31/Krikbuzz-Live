package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.util.UUID;
import java.util.Map;
@Entity @Table(name = "match_event_outbox", uniqueConstraints = @UniqueConstraint(name = "uq_outbox_delivery", columnNames = "delivery_id"))
public class MatchEventOutbox {
    @Id @UuidGenerator private UUID id;
    @OneToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "delivery_id", nullable = false) private DeliveryRecord delivery;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "match_id", nullable = false) private CricketMatch match;
    @Column(nullable = false) private long seq;
    @Column(name = "event_type", nullable = false, length = 40) private String eventType;
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false, columnDefinition = "jsonb") private Map<String, Object> payload;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "published_at") private Instant publishedAt;
    @Column(nullable = false) private int attempts;
    protected MatchEventOutbox() { }
    public MatchEventOutbox(DeliveryRecord delivery, CricketMatch match, long seq, String eventType, Map<String, Object> payload) {
        this.delivery = delivery; this.match = match; this.seq = seq; this.eventType = eventType;
        this.payload = payload; this.createdAt = Instant.now();
    }
    public UUID getId() { return id; }
}
