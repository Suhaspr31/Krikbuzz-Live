package com.krikbuzz.live.chat;

import java.util.List;

public record ChatHistoryPage(String matchId, int limit, List<ChatMessageDto> messages, Long nextCursor) { }
