package com.krikbuzz.live.auth;
final class AuthExceptions {
    private AuthExceptions() { }
    static final class DuplicateEmail extends RuntimeException { DuplicateEmail() { super("An account with this email already exists"); } }
    static final class InvalidCredentials extends RuntimeException { InvalidCredentials() { super("Invalid email or password"); } }
}
