package com.krikbuzz.live.domain;
import jakarta.persistence.*;
import org.hibernate.annotations.UuidGenerator;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name = "delivery_record", uniqueConstraints = {
        @UniqueConstraint(name = "uq_delivery_match_seq", columnNames = {"match_id", "seq"}),
        @UniqueConstraint(name = "uq_delivery_cycle_innings_over_ball", columnNames = {"innings_id", "over_number", "delivery_in_over"})})
public class DeliveryRecord {
    @Id @UuidGenerator private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "match_id", nullable = false) private CricketMatch match;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "cycle_id", nullable = false) private MatchCycle cycle;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "innings_id", nullable = false) private InningsState innings;
    @Column(nullable = false) private long seq;
    @Column(name = "over_number", nullable = false) private int overNumber;
    @Column(name = "delivery_in_over", nullable = false) private short deliveryInOver;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "striker_id") private Player striker;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "non_striker_id") private Player nonStriker;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "bowler_id") private Player bowler;
    @Column(name = "batter_runs", nullable = false) private short batterRuns;
    @Column(name = "wide_runs", nullable = false) private short wideRuns;
    @Column(name = "no_ball_runs", nullable = false) private short noBallRuns;
    @Column(name = "bye_runs", nullable = false) private short byeRuns;
    @Column(name = "leg_bye_runs", nullable = false) private short legByeRuns;
    @Column(name = "penalty_runs", nullable = false) private short penaltyRuns;
    @Column(name = "total_runs", nullable = false) private short totalRuns;
    @Column(name = "legal_delivery", nullable = false) private boolean legalDelivery;
    @Column(nullable = false) private boolean wicket;
    @Column(name = "dismissal_type", length = 32) private String dismissalType;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "dismissed_player_id") private Player dismissedPlayer;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    protected DeliveryRecord() { }
    public DeliveryRecord(CricketMatch match, MatchCycle cycle, InningsState innings, long seq, int overNumber, short deliveryInOver,
                          short batterRuns, short wideRuns, short noBallRuns, short byeRuns, short legByeRuns, short penaltyRuns,
                          short totalRuns, boolean legalDelivery, boolean wicket, String dismissalType, Player dismissedPlayer) {
        this.match = match; this.cycle = cycle; this.innings = innings; this.seq = seq; this.overNumber = overNumber;
        this.deliveryInOver = deliveryInOver; this.batterRuns = batterRuns; this.wideRuns = wideRuns; this.noBallRuns = noBallRuns;
        this.byeRuns = byeRuns; this.legByeRuns = legByeRuns; this.penaltyRuns = penaltyRuns; this.totalRuns = totalRuns;
        this.legalDelivery = legalDelivery; this.wicket = wicket; this.dismissalType = dismissalType; this.dismissedPlayer = dismissedPlayer;
        this.createdAt = Instant.now();
    }
    public DeliveryRecord(CricketMatch match, MatchCycle cycle, InningsState innings, long seq, int overNumber, short deliveryInOver,
                          Player striker, Player nonStriker, Player bowler, short batterRuns, short wideRuns, short noBallRuns,
                          short byeRuns, short legByeRuns, short penaltyRuns, short totalRuns, boolean legalDelivery,
                          boolean wicket, String dismissalType, Player dismissedPlayer) {
        this(match, cycle, innings, seq, overNumber, deliveryInOver, batterRuns, wideRuns, noBallRuns, byeRuns, legByeRuns,
                penaltyRuns, totalRuns, legalDelivery, wicket, dismissalType, dismissedPlayer);
        this.striker = striker; this.nonStriker = nonStriker; this.bowler = bowler;
    }
    public UUID getId() { return id; }
    public Instant getCreatedAt() { return createdAt; }
    public String matchId() { return match.getId(); }
    public long sequence() { return seq; }
    public void applyToInnings(InningsState managedInnings) { managedInnings.applyDelivery(totalRuns, legalDelivery, wicket); }
    public java.util.UUID inningsId() { return innings.getId(); }
    public int teamRuns() { return totalRuns; }
    public boolean legal() { return legalDelivery; }
    public boolean hasWicket() { return wicket; }
    public int getOverNumber() { return overNumber; }
    public short getDeliveryInOver() { return deliveryInOver; }
    public short getBatterRuns() { return batterRuns; }
    public short getWideRuns() { return wideRuns; }
    public short getNoBallRuns() { return noBallRuns; }
    public short getByeRuns() { return byeRuns; }
    public short getLegByeRuns() { return legByeRuns; }
    public short getPenaltyRuns() { return penaltyRuns; }
    public short getTotalRuns() { return totalRuns; }
    public String getDismissalType() { return dismissalType; }
    public Player getStriker() { return striker; }
    public Player getNonStriker() { return nonStriker; }
    public Player getBowler() { return bowler; }
    public Player getDismissedPlayer() { return dismissedPlayer; }
    public MatchCycle getCycle() { return cycle; }
    public InningsState getInnings() { return innings; }
}
