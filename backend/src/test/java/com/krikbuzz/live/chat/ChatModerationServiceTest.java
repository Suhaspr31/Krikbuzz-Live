package com.krikbuzz.live.chat;

import com.krikbuzz.live.persistence.ChatMessageRepository;
import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.util.UUID;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatModerationServiceTest {
    private final AtomicInteger duplicateLookups = new AtomicInteger();
    private final AtomicBoolean duplicate = new AtomicBoolean();
    private final ChatMessageRepository messages = (ChatMessageRepository) Proxy.newProxyInstance(
            ChatMessageRepository.class.getClassLoader(), new Class<?>[]{ChatMessageRepository.class},
            (proxy, method, args) -> {
                if (method.getName().equals("existsByMatch_IdAndUser_IdAndTextAndCreatedAtAfter")) {
                    duplicateLookups.incrementAndGet(); return duplicate.get();
                }
                if (method.getName().equals("toString")) return "ChatMessageRepositoryTestProxy";
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                return null;
            });
    private final ChatModerationService moderation = new ChatModerationService(messages, "matchfixing,blockedphrase", 100, Clock.systemUTC());

    @Test void normalizesUnicodeAndWhitespaceWithoutChangingVisibleText() {
        assertThat(moderation.normalizeAndValidate("  great\ninnings\t🙂  ")).isEqualTo("great innings 🙂");
    }

    @Test void rejectsEmptyOversizedMalformedUnicodeAndControlCharacters() {
        assertThatThrownBy(() -> moderation.normalizeAndValidate(" \n\t ")).isInstanceOf(ChatExceptions.InvalidMessage.class);
        assertThatThrownBy(() -> moderation.normalizeAndValidate("x".repeat(101))).isInstanceOf(ChatExceptions.InvalidMessage.class);
        assertThatThrownBy(() -> moderation.normalizeAndValidate("hello\u0000world")).isInstanceOf(ChatExceptions.InvalidMessage.class);
        assertThatThrownBy(() -> moderation.normalizeAndValidate("\uD800")).isInstanceOf(ChatExceptions.InvalidMessage.class);
    }

    @Test void rejectsConfiguredBlockedTermsAndExcessiveLinksButAllowsNormalChat() {
        UUID user = UUID.randomUUID();
        assertThat(moderation.normalizeAndValidate("great innings, well played")).isEqualTo("great innings, well played");
        moderation.requireAccepted("demo", user, "great innings, well played");
        assertThatThrownBy(() -> moderation.requireAccepted("demo", user, "please discuss matchfixing"))
                .isInstanceOf(ChatExceptions.RejectedMessage.class);
        assertThatThrownBy(() -> moderation.requireAccepted("demo", user,
                "https://a.example https://b.example https://c.example")).isInstanceOf(ChatExceptions.RejectedMessage.class);
        assertThat(duplicateLookups).hasValue(1);
    }

    @Test void rejectsRepeatedIdenticalMessageFromSameUser() {
        UUID user = UUID.randomUUID();
        duplicate.set(true);
        assertThatThrownBy(() -> moderation.requireAccepted("demo", user, "same text"))
                .isInstanceOf(ChatExceptions.RejectedMessage.class);
        assertThat(duplicateLookups).hasValue(1);
    }
}
