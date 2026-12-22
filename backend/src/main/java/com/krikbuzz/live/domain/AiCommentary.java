package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name = "ai_commentary")
public class AiCommentary {
    @Id @Column(name = "delivery_id") private UUID deliveryId;
    @MapsId @OneToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "delivery_id", nullable = false) private DeliveryRecord delivery;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private CommentaryStatus status = CommentaryStatus.PENDING;
    @Column(columnDefinition = "text") private String commentary;
    @Column(length = 80) private String provider;
    @Column(length = 120) private String model;
    @Column(name = "error_code", length = 80) private String errorCode;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    protected AiCommentary() { }
    public AiCommentary(DeliveryRecord delivery) { this.delivery = delivery; this.createdAt = Instant.now(); this.updatedAt = createdAt; }
}
