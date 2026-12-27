package com.krikbuzz.live.ai;

import org.springframework.stereotype.Component;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Optional;
import java.util.List;

@Component
public class DeterministicMatchAnswers {
    private static final Pattern OVER_REFERENCE = Pattern.compile("\\bover\\s+(\\d{1,2}|first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|eleventh|twelfth|thirteenth|fourteenth|fifteenth|sixteenth|seventeenth|eighteenth|nineteenth|twentieth)(?:st|nd|rd|th)?\\b|\\b(\\d{1,2}|first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|eleventh|twelfth|thirteenth|fourteenth|fifteenth|sixteenth|seventeenth|eighteenth|nineteenth|twentieth)(?:st|nd|rd|th)?\\s+over\\b");
    public Optional<String> answer(MatchSnapshot snapshot, String question) {
        String q = question.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
        boolean asksNonStriker = q.contains("non striker") || q.contains("nonstriker");
        boolean asksBothBatters = asksNonStriker || q.contains("current batters") || q.contains("at the crease")
                || q.contains("currently batting");
        if (asksBothBatters) {
            if (snapshot.striker() == null || snapshot.nonStriker() == null)
                return Optional.of("The stored match snapshot does not identify both current batters.");
            return Optional.of("The current striker is " + snapshot.striker() + "; the non-striker is " + snapshot.nonStriker() + ".");
        }
        if (q.contains("striker") || q.contains("on strike")) return snapshot.striker() == null
                ? Optional.of("The stored match snapshot does not identify the current striker.")
                : Optional.of("The current striker is " + snapshot.striker() + ".");
        if (q.contains("player") || q.contains("batter") || q.contains("bowler") || q.contains("captain")) return Optional.empty();
        if (q.contains("last ball") || q.contains("latest ball") || q.contains("most recent ball")) return lastBall(snapshot);
        Matcher overReference = OVER_REFERENCE.matcher(q);
        if (overReference.find()) {
            int userOver = overNumber(overReference.group(1) == null ? overReference.group(2) : overReference.group(1));
            if (userOver == 0) return Optional.of("Overs are numbered from 1 in questions; over 0 is not a valid user-facing over.");
            if (userOver > 0) {
                int over = userOver - 1;
                if (q.contains("after")) return scoreAfterOver(snapshot, over, userOver);
                if (q.contains("wicket") || q.contains("dismiss")) return wicketsInOver(snapshot, over, userOver);
                if (q.contains("run") && !q.contains("run rate")) return runsInOver(snapshot, over, userOver);
                return overSummary(snapshot, over, userOver);
            }
        }
        if (q.contains("previous over")) return previousOver(snapshot);
        if (q.contains("last over") || q.contains("latest over")) return lastOver(snapshot);
        if (q.contains("run rate") || q.contains("scoring rate")) {
            return Optional.of(snapshot.battingTeam() == null ? "A current innings and run rate are not available yet."
                    : "The current run rate is " + snapshot.runRate().toPlainString() + " runs per over.");
        }
        if (q.contains("wicket")) return snapshot.battingTeam() == null ? Optional.empty()
                : Optional.of(snapshot.wickets() + " wickets have fallen in " + snapshot.battingTeam() + "'s current innings.");
        if (q.contains("which innings") || q.contains("current innings") || q.contains("innings number")) {
            return snapshot.battingTeam() == null ? Optional.empty()
                    : Optional.of("The current innings is innings " + snapshot.innings() + " for " + snapshot.battingTeam() + ".");
        }
        if (q.contains("who is batting") || q.contains("batting team")) return snapshot.battingTeam() == null ? Optional.empty()
                : Optional.of(snapshot.battingTeam() + " are batting in innings " + snapshot.innings() + ".");
        if (q.contains("current over") || q.contains("overs completed") || q.contains("how many overs")) {
            return snapshot.battingTeam() == null ? Optional.empty()
                    : Optional.of("The current innings is at " + snapshot.overs() + "." + snapshot.balls() + " overs.");
        }
        if (q.contains("score") || q.contains("runs")) {
            if (q.contains("need") || q.contains("required to win") || q.contains("to win")) {
                if (snapshot.target() == null) return Optional.empty();
                return Optional.of(Math.max(0, snapshot.target() - snapshot.runs()) + " runs are needed to reach the target of " + snapshot.target() + ".");
            }
            return snapshot.battingTeam() == null ? Optional.empty()
                    : Optional.of(snapshot.battingTeam() + " are " + snapshot.runs() + " for " + snapshot.wickets()
                    + " after " + snapshot.overs() + "." + snapshot.balls() + " overs.");
        }
        if (q.contains("boundary") || q.contains("boundaries")) {
            if (snapshot.recentDeliveries().isEmpty()) return Optional.empty();
            long count = snapshot.recentDeliveries().stream().filter(ball -> ball.batterRuns() == 4 || ball.batterRuns() == 6).count();
            return Optional.of(count + " batter boundaries appear in the latest " + snapshot.recentDeliveries().size() + " stored deliveries.");
        }
        return Optional.empty();
    }

    private Optional<String> previousOver(MatchSnapshot snapshot) {
        int previous = snapshot.overs() - 1;
        if (previous < 0) return Optional.of("No completed over is recorded in the current innings yet.");
        return overSummary(snapshot, previous, previous + 1);
    }

    private Optional<String> overSummary(MatchSnapshot snapshot, int over, int userOver) {
        List<DeliveryFact> balls = ballsInOver(snapshot, over);
        if (balls.isEmpty()) return Optional.of("No deliveries are recorded for over " + userOver + " in the current innings.");
        int runs = balls.stream().mapToInt(DeliveryFact::totalRuns).sum();
        long wickets = balls.stream().filter(DeliveryFact::wicket).count();
        long boundaries = balls.stream().filter(ball -> ball.batterRuns() == 4 || ball.batterRuns() == 6).count();
        boolean complete = balls.stream().filter(DeliveryFact::legal).count() >= 6 || over < snapshot.overs();
        String phase = complete ? "" : " so far";
        String outcomes = balls.stream().map(ball -> ball.wicket() ? "W" : Integer.toString(ball.totalRuns()))
                .collect(java.util.stream.Collectors.joining(", "));
        return Optional.of("Over " + userOver + phase + ": " + runs + " runs, " + wickets + (wickets == 1 ? " wicket, " : " wickets, ")
                + boundaries + " batter boundaries across " + balls.size() + " deliveries (" + outcomes + ").");
    }

    private Optional<String> runsInOver(MatchSnapshot snapshot, int over, int userOver) {
        List<DeliveryFact> balls = ballsInOver(snapshot, over);
        if (balls.isEmpty()) return Optional.of("No deliveries are recorded for over " + userOver + " in the current innings.");
        int runs = balls.stream().mapToInt(DeliveryFact::totalRuns).sum();
        return Optional.of("Over " + userOver + " has " + runs + " total team runs recorded" + (over < snapshot.overs() || balls.stream().filter(DeliveryFact::legal).count() >= 6 ? "." : " so far."));
    }

    private Optional<String> wicketsInOver(MatchSnapshot snapshot, int over, int userOver) {
        List<DeliveryFact> balls = ballsInOver(snapshot, over);
        if (balls.isEmpty()) return Optional.of("No deliveries are recorded for over " + userOver + " in the current innings.");
        long wickets = balls.stream().filter(DeliveryFact::wicket).count();
        return Optional.of(wickets + (wickets == 1 ? " wicket fell" : " wickets fell") + " in over " + userOver
                + (over < snapshot.overs() || balls.stream().filter(DeliveryFact::legal).count() >= 6 ? "." : " so far."));
    }

    private Optional<String> scoreAfterOver(MatchSnapshot snapshot, int over, int userOver) {
        List<DeliveryFact> balls = snapshot.recentDeliveries().stream().filter(ball -> ball.cycle() == snapshot.cycle()
                && ball.innings() == snapshot.innings() && ball.over() <= over).toList();
        if (balls.isEmpty()) return Optional.of("No deliveries are recorded through over " + userOver + " in the current innings.");
        List<DeliveryFact> targetBalls = ballsInOver(snapshot, over);
        boolean complete = targetBalls.stream().filter(DeliveryFact::legal).count() >= 6 || over < snapshot.overs();
        if (!complete) return Optional.of("Over " + userOver + " is still in progress, so its end-of-over score is not available yet.");
        int runs = balls.stream().mapToInt(DeliveryFact::totalRuns).sum();
        long wickets = balls.stream().filter(DeliveryFact::wicket).count();
        return Optional.of(snapshot.battingTeam() + " were " + runs + " for " + wickets + " after over " + userOver + ".");
    }

    private Optional<String> lastBall(MatchSnapshot snapshot) {
        if (snapshot.recentDeliveries().isEmpty()) return Optional.of("No delivery has been recorded in the current innings yet.");
        DeliveryFact ball = snapshot.recentDeliveries().getLast();
        String outcome = ball.wicket() ? "a wicket" : ball.totalRuns() + (ball.totalRuns() == 1 ? " total run" : " total runs");
        String bat = ball.batterRuns() == 0 ? "" : ", including " + ball.batterRuns() + " off the bat";
        return Optional.of("The last recorded ball was delivery " + ball.ball() + " of over " + (ball.over() + 1) + ": " + outcome + bat + ".");
    }

    private List<DeliveryFact> ballsInOver(MatchSnapshot snapshot, int over) {
        return snapshot.recentDeliveries().stream().filter(ball -> ball.cycle() == snapshot.cycle()
                && ball.innings() == snapshot.innings() && ball.over() == over).toList();
    }

    private int overNumber(String value) {
        try { return Integer.parseInt(value); }
        catch (NumberFormatException ignored) {
            return switch (value) {
                case "first" -> 1; case "second" -> 2; case "third" -> 3; case "fourth" -> 4; case "fifth" -> 5;
                case "sixth" -> 6; case "seventh" -> 7; case "eighth" -> 8; case "ninth" -> 9; case "tenth" -> 10;
                case "eleventh" -> 11; case "twelfth" -> 12; case "thirteenth" -> 13; case "fourteenth" -> 14;
                case "fifteenth" -> 15; case "sixteenth" -> 16; case "seventeenth" -> 17; case "eighteenth" -> 18;
                case "nineteenth" -> 19; case "twentieth" -> 20; default -> 0;
            };
        }
    }

    private Optional<String> lastOver(MatchSnapshot snapshot) {
        var balls = snapshot.latestOver();
        if (balls.isEmpty()) return Optional.empty();
        int runs = balls.stream().mapToInt(DeliveryFact::totalRuns).sum();
        long wickets = balls.stream().filter(DeliveryFact::wicket).count();
        long boundaries = balls.stream().filter(ball -> ball.batterRuns() == 4 || ball.batterRuns() == 6).count();
        int over = balls.getLast().over();
        return Optional.of("In over " + (over + 1) + ", " + runs + " runs and " + wickets + " wickets were recorded, including " + boundaries + " batter boundaries.");
    }
}
