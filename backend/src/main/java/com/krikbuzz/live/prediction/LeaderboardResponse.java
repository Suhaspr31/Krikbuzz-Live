package com.krikbuzz.live.prediction;

import java.util.List;

public record LeaderboardResponse(String matchId, int page, int size, long totalEntries,
                                  List<LeaderboardEntry> entries) { }
