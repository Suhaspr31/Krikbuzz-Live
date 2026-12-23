package com.krikbuzz.live.chat;

public record ChatCommittedEvent(String matchId, long chatSeq) { }
