package com.krikbuzz.live.auth;
import java.util.UUID;
public record PublicUserResponse(UUID id, String email, String name, String role) { }
