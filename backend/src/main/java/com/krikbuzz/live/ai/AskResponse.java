package com.krikbuzz.live.ai;

import java.time.Instant;
import java.util.List;

public record AskResponse(String answer, String matchId, long snapshotSeq, Instant snapshotAt,
                          String source, List<String> limitations) { }
