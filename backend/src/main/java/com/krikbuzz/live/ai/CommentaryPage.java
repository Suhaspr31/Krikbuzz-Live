package com.krikbuzz.live.ai;

import java.util.List;

public record CommentaryPage(String matchId, int limit, List<CommentaryResponse> commentary, Long nextCursor) { }
