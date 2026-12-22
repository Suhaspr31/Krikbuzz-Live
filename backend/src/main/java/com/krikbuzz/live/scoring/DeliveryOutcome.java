package com.krikbuzz.live.scoring;
/** Extras include the base wide/no-ball penalty. */
public record DeliveryOutcome(short batterRuns, short wideRuns, short noBallRuns, short byeRuns, short legByeRuns, short penaltyRuns, DismissalType dismissal, BatterPosition dismissedPosition) {
    public static DeliveryOutcome bat(short runs) { return new DeliveryOutcome(runs, (short)0, (short)0, (short)0, (short)0, (short)0, null, null); }
    public static DeliveryOutcome wide(short totalWideRuns) { return new DeliveryOutcome((short)0, totalWideRuns, (short)0, (short)0, (short)0, (short)0, null, null); }
    public static DeliveryOutcome noBall(short noBallExtras, short batterRuns) { return new DeliveryOutcome(batterRuns, (short)0, noBallExtras, (short)0, (short)0, (short)0, null, null); }
    public static DeliveryOutcome wicket(DismissalType type, BatterPosition position) { return new DeliveryOutcome((short)0, (short)0, (short)0, (short)0, (short)0, (short)0, type, position); }
    public boolean legal() { return wideRuns == 0 && noBallRuns == 0; }
    public boolean wicket() { return dismissal != null; }
    public short totalRuns() { return (short)(batterRuns + wideRuns + noBallRuns + byeRuns + legByeRuns + penaltyRuns); }
    int rotationRuns() { return batterRuns + Math.max(0, wideRuns - 1) + Math.max(0, noBallRuns - 1) + byeRuns + legByeRuns; }
    public void validate() {
        if (batterRuns < 0 || wideRuns < 0 || noBallRuns < 0 || byeRuns < 0 || legByeRuns < 0 || penaltyRuns < 0) throw new IllegalArgumentException("Runs and extras cannot be negative");
        if (wideRuns > 0 && (noBallRuns > 0 || batterRuns > 0 || byeRuns > 0 || legByeRuns > 0)) throw new IllegalArgumentException("Wide cannot combine with batter, no-ball, bye or leg-bye runs");
        if (noBallRuns > 0 && wideRuns > 0) throw new IllegalArgumentException("Wide and no-ball cannot be combined");
        if (byeRuns > 0 && legByeRuns > 0) throw new IllegalArgumentException("Byes and leg-byes cannot both be charged");
        if ((byeRuns > 0 || legByeRuns > 0) && batterRuns > 0) throw new IllegalArgumentException("Batter runs cannot combine with byes or leg-byes");
        if ((dismissal == null) != (dismissedPosition == null)) throw new IllegalArgumentException("Dismissal and dismissed position must be supplied together");
        if (wideRuns > 0 && dismissal != null && dismissal != DismissalType.RUN_OUT && dismissal != DismissalType.STUMPED) throw new IllegalArgumentException("Only run out or stumping is supported on a wide");
        if (noBallRuns > 0 && dismissal != null && dismissal != DismissalType.RUN_OUT) throw new IllegalArgumentException("Only run out is supported on a no-ball");
    }
}
