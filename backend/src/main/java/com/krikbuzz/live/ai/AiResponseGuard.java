package com.krikbuzz.live.ai;

import org.springframework.stereotype.Component;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.math.BigDecimal;

@Component
public class AiResponseGuard {
    private static final Pattern NUMBER = Pattern.compile("(?<![A-Za-z])\\d+(?:\\.\\d+)?");
    public String validate(String output, Set<String> groundedNumbers, int maxLength) {
        if (output == null) throw new IllegalArgumentException("empty_ai_response");
        String text = output.strip();
        if (text.isEmpty() || text.codePointCount(0, text.length()) > maxLength || text.contains("<") || text.contains(">") || text.contains("```")) {
            throw new IllegalArgumentException("invalid_ai_response");
        }
        Matcher numbers = NUMBER.matcher(text);
        while (numbers.find()) {
            String normalized = new BigDecimal(numbers.group()).stripTrailingZeros().toPlainString();
            boolean grounded = groundedNumbers.stream().anyMatch(value -> {
                try { return new BigDecimal(value).stripTrailingZeros().toPlainString().equals(normalized); }
                catch (NumberFormatException ignored) { return false; }
            });
            if (!grounded) throw new IllegalArgumentException("ungrounded_ai_number");
        }
        return text;
    }
}
