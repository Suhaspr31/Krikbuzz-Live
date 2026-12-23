package com.krikbuzz.live.ai;

import org.springframework.stereotype.Service;

@Service
public class DeterministicFallbackService {
    public String commentary(DeliveryContext ball) {
        String result;
        if (ball.wicket()) result = "Wicket! " + safeDismissal(ball.dismissal()) + " ends the delivery.";
        else if (ball.batterRuns() == 6) result = "Six! A clean strike sends the ball over the boundary.";
        else if (ball.batterRuns() == 4) result = "Four! The batter finds the boundary.";
        else if (ball.totalRuns() == 0) result = ball.legal() ? "A dot ball keeps the score unchanged." : "An extra is called; no legal ball is added.";
        else if (!ball.legal()) result = "The delivery adds runs from an extra.";
        else if (ball.totalRuns() == 1) result = "A single moves the score along.";
        else result = "The delivery adds runs to the innings.";
        if (ball.overComplete()) result += " The over is complete.";
        return result;
    }
    private String safeDismissal(String dismissal) {
        if (dismissal == null || !dismissal.matches("[A-Z_]{2,32}")) return "A dismissal";
        return dismissal.toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }
}
