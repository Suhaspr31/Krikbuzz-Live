package com.krikbuzz.live.ai;

import java.time.Instant;
import java.util.UUID;

public record CommentaryResponse(UUID deliveryId, long seq, int cycle, int innings, int over, int ball,
                                 String status, String commentary, String source, Instant deliveryCreatedAt) { }
