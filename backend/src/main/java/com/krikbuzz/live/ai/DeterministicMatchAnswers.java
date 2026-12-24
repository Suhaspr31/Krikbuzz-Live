package com.krikbuzz.live.ai;

import org.springframework.stereotype.Component;
import java.util.Locale;
import java.util.Optional;

@Component
public class DeterministicMatchAnswers {
    public Optional<String> answer(MatchSnapshot snapshot, String question) {
        String q = question.toLowerCase(Locale.ROOT);
        if (q.contains("player") || q.contains("batter") || q.contains("bowler") || q.contains("captain")) return Optional.empty();
        if (q.contains("last over") || q.contains("latest over")) return lastOver(snapshot);
        if (q.contains("run rate") || q.contains("scoring rate")) {
            return Optional.of(snapshot.battingTeam() == null ? "A current innings and run rate are not available yet."
                    : "The current run rate is " + snapshot.runRate().toPlainString() + " runs per over.");
        }
        if (q.contains("wicket")) return snapshot.battingTeam() == null ? Optional.empty()
                : Optional.of(snapshot.wickets() + " wickets have fallen in " + snapshot.battingTeam() + "'s current innings.");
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
