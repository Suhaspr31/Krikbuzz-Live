package com.krikbuzz.live.chat;

import com.krikbuzz.live.persistence.ChatMessageRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** Deterministic free baseline. This is not semantic or AI moderation. */
@Service
public class ChatModerationService {
    private static final Pattern URL = Pattern.compile("(?i)(https?://|www\\.)[^\\s]+", Pattern.UNICODE_CHARACTER_CLASS);
    private final ChatMessageRepository messages;
    private final List<String> blockedTerms;
    private final int maxLength;
    private final Clock clock;

    @Autowired
    public ChatModerationService(ChatMessageRepository messages,
                                 @Value("${app.chat.blocked-terms:}") String configuredTerms,
                                 @Value("${app.chat.max-length:500}") int maxLength) {
        this(messages, configuredTerms, maxLength, Clock.systemUTC());
    }

    ChatModerationService(ChatMessageRepository messages, String configuredTerms, int maxLength, Clock clock) {
        if (maxLength < 1 || maxLength > 1000) throw new IllegalArgumentException("Chat max length must be between 1 and 1000");
        this.messages = messages;
        this.maxLength = maxLength;
        this.clock = clock;
        this.blockedTerms = Arrays.stream(configuredTerms.split(","))
                .map(String::strip).filter(term -> !term.isEmpty()).map(term -> term.toLowerCase(Locale.ROOT)).toList();
    }

    public String normalizeAndValidate(String raw) {
        if (raw == null) throw new ChatExceptions.InvalidMessage("Message text is required");
        String canonical = Normalizer.normalize(raw, Normalizer.Form.NFC);
        StringBuilder clean = new StringBuilder(canonical.length());
        boolean whitespace = true;
        for (int offset = 0; offset < canonical.length();) {
            int cp = canonical.codePointAt(offset);
            offset += Character.charCount(cp);
            if (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE) {
                throw new ChatExceptions.InvalidMessage("Message contains malformed Unicode");
            }
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                if (!whitespace) clean.append(' ');
                whitespace = true;
                continue;
            }
            if (Character.isISOControl(cp)) throw new ChatExceptions.InvalidMessage("Message contains control characters");
            clean.appendCodePoint(cp);
            whitespace = false;
        }
        String text = clean.toString().strip();
        if (text.isEmpty()) throw new ChatExceptions.InvalidMessage("Message cannot be empty");
        if (text.codePointCount(0, text.length()) > maxLength) {
            throw new ChatExceptions.InvalidMessage("Message exceeds " + maxLength + " characters");
        }
        return text;
    }

    public void requireAccepted(String matchId, UUID userId, String normalizedText) {
        String folded = normalizedText.toLowerCase(Locale.ROOT);
        if (blockedTerms.stream().anyMatch(folded::contains)) {
            throw new ChatExceptions.RejectedMessage("Message was rejected by chat moderation");
        }
        if (URL.matcher(normalizedText).results().count() > 2) {
            throw new ChatExceptions.RejectedMessage("Message contains too many links");
        }
        if (messages.existsByMatch_IdAndUser_IdAndTextAndCreatedAtAfter(matchId, userId, normalizedText,
                clock.instant().minus(Duration.ofSeconds(30)))) {
            throw new ChatExceptions.RejectedMessage("Repeated identical message was rejected");
        }
    }
}
