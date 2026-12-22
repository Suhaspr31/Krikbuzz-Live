package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import org.hibernate.annotations.UuidGenerator;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name = "prediction_award", uniqueConstraints = @UniqueConstraint(name = "uq_prediction_award_prediction", columnNames = "prediction_id"))
public class PredictionAward {
    @Id @UuidGenerator private UUID id;
    @OneToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "prediction_id", nullable = false) private Prediction prediction;
    @Column(nullable = false) private short points;
    @Column(name = "actual_bucket", nullable = false, length = 8) private PredictionBucket actualBucket;
    @Column(name = "settled_at", nullable = false, updatable = false) private Instant settledAt;
    protected PredictionAward() { }
    public PredictionAward(Prediction prediction, short points, PredictionBucket actualBucket) {
        this.prediction = prediction; this.points = points; this.actualBucket = actualBucket; this.settledAt = Instant.now();
    }
}
