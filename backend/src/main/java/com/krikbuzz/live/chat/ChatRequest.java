package com.krikbuzz.live.chat;

import jakarta.validation.constraints.NotNull;

public record ChatRequest(@NotNull String text) { }
