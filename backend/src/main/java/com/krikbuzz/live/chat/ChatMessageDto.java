package com.krikbuzz.live.chat;

import java.time.Instant;
import java.util.UUID;

/** Public chat projection. It deliberately omits account identifiers, email addresses, roles and credentials. */
public record ChatMessageDto(String type, UUID id, String matchId, long chatSeq,
                             String sender, String text, Instant createdAt) { }
