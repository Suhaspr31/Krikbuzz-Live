package com.krikbuzz.live.auth;
import com.krikbuzz.live.domain.AppUser;
import com.krikbuzz.live.domain.UserRole;
import com.krikbuzz.live.persistence.AppUserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Locale;
@Service
public class AuthService {
    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokens;
    public AuthService(AppUserRepository users, PasswordEncoder passwordEncoder, JwtTokenService jwtTokens) { this.users = users; this.passwordEncoder = passwordEncoder; this.jwtTokens = jwtTokens; }
    @Transactional
    public AuthResponse signup(SignupRequest request) {
        String normalized = normalize(request.email());
        if (users.existsByEmailNormalized(normalized)) throw new AuthExceptions.DuplicateEmail();
        AppUser user = new AppUser(request.email(), passwordEncoder.encode(request.password()), request.name().trim(), UserRole.FAN);
        try { users.saveAndFlush(user); } catch (DataIntegrityViolationException duplicateRace) { throw new AuthExceptions.DuplicateEmail(); }
        return response(user);
    }
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        AppUser user = users.findByEmailNormalized(normalize(request.email())).orElse(null);
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) throw new AuthExceptions.InvalidCredentials();
        return response(user);
    }
    private AuthResponse response(AppUser user) { return new AuthResponse(jwtTokens.issue(user), new PublicUserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole().name())); }
    private String normalize(String email) { return email.trim().toLowerCase(Locale.ROOT); }
}
